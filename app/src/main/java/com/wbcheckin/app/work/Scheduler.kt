package com.wbcheckin.app.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.wbcheckin.app.prefs.Settings
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * 定时调度：闹钟负责"准点"，WorkManager 周期任务负责"兜底"。
 *
 * 为什么不只用 WorkManager：OneTimeWork 的 initialDelay 在 Doze / 厂商省电策略下会被推迟到
 * 下一个维护窗口，小米这类机型上可能晚几十分钟到几小时，表现就是"到点没自动领"。
 * 所以改成 AlarmManager.setExactAndAllowWhileIdle 准点唤醒，收到广播后再入队 Worker 做网络请求；
 * 同时保留 15 分钟周期巡检 + 开机/解锁补偿，闹钟被系统掐掉也能在 15 分钟内自愈。
 */
object Scheduler {

    const val ACTION_DAILY = "com.wbcheckin.app.action.DAILY_CHECKIN"
    const val ACTION_TRAVEL = "com.wbcheckin.app.action.TRAVEL_CLAIM"

    private const val RC_DAILY = 1001
    private const val RC_TRAVEL = 1002

    private const val CATCHUP_WORK = "wb_daily_catchup"
    private const val TRAVEL_WATCH_WORK = "wb_travel_watch"
    private const val DAILY_NOW_WORK = "wb_daily_now"
    private const val TRAVEL_NOW_WORK = "wb_travel_now"

    /** 巡检周期：WorkManager 允许的最小值 */
    private const val TRAVEL_WATCH_MINUTES = 15L
    private const val CATCHUP_HOURS = 6L

    /**
     * 统一入口：App 启动 / 开机 / 解锁 / 充电 / 更新后在调用。
     * 幂等——重复调用只是把闹钟和周期任务重新对齐一次，不会重复执行。
     */
    fun reconcile(context: Context) {
        val s = Settings(context)
        if (s.autoEnabled) {
            scheduleDaily(context)
            ensureCatchup(context)
        } else {
            cancelDaily(context)
        }
        if (s.travelEnabled) {
            ensureTravelWatch(context)
            syncTravelAlarm(context)
        } else {
            cancelTravelChain(context)
        }
    }

    // ---------------- 每日签到 ----------------

    /** 排下一次签到闹钟，并记下触发时刻给界面展示。 */
    fun scheduleDaily(context: Context) {
        val s = Settings(context)
        if (!s.autoEnabled) {
            cancelDaily(context)
            return
        }
        val triggerAt = System.currentTimeMillis() + delayToNext(s.hour, s.minute)
        setAlarm(context, triggerAt, ACTION_DAILY, RC_DAILY)
        s.nextDailyWakeAt = triggerAt
    }

    fun cancel(context: Context) {
        cancelDaily(context)
        cancelTravelChain(context)
    }

    private fun cancelDaily(context: Context) {
        cancelAlarm(context, ACTION_DAILY, RC_DAILY)
        Settings(context).nextDailyWakeAt = 0L
        WorkManager.getInstance(context).cancelUniqueWork(CATCHUP_WORK)
    }

    /** 6 小时一次的兜底补签（只在今天错过了设定时刻时才真正执行）。 */
    private fun ensureCatchup(context: Context) {
        val request = PeriodicWorkRequestBuilder<DailyCatchupWorker>(CATCHUP_HOURS, TimeUnit.HOURS)
            .setConstraints(netConstraint())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(CATCHUP_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    // ---------------- 派小猫旅行 ----------------

    /**
     * 按"距到达还剩多少毫秒"排一个准点闹钟；提前 20 秒唤醒，让领奖请求在到站那一刻就发出去。
     * 到达时间未知（没有在途的猫）时取消闹钟，交给 15 分钟巡检兜底。
     */
    fun scheduleTravelClaim(context: Context, arriveInMs: Long?) {
        val s = Settings(context)
        if (!s.travelEnabled) {
            cancelTravelAlarm(context)
            return
        }
        if (arriveInMs == null) {
            cancelTravelAlarm(context)
            return
        }
        val delay = (arriveInMs - 20_000L).coerceIn(30_000L, 24 * 3600 * 1000L)
        val triggerAt = System.currentTimeMillis() + delay
        setAlarm(context, triggerAt, ACTION_TRAVEL, RC_TRAVEL)
        s.nextTravelWakeAt = triggerAt
    }

    fun cancelTravelAlarm(context: Context) {
        cancelAlarm(context, ACTION_TRAVEL, RC_TRAVEL)
        Settings(context).nextTravelWakeAt = 0L
    }

    fun cancelTravelChain(context: Context) {
        cancelTravelAlarm(context)
        WorkManager.getInstance(context).cancelUniqueWork(TRAVEL_WATCH_WORK)
    }

    /** 15 分钟一次的兜底巡检：闹钟失灵时最多 15 分钟内补上领奖。 */
    private fun ensureTravelWatch(context: Context) {
        val request =
            PeriodicWorkRequestBuilder<TravelWatchWorker>(TRAVEL_WATCH_MINUTES, TimeUnit.MINUTES)
                .setConstraints(netConstraint())
                .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(TRAVEL_WATCH_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** 用已落盘的到达时间把旅行闹钟重新排上（App 重启 / 开机后恢复）。 */
    private fun syncTravelAlarm(context: Context) {
        val accounts = com.wbcheckin.app.data.AccountStore(context).loadAll().filter { it.enabled }
        val now = System.currentTimeMillis()
        // 已经到站还没领的，5 秒后立刻处理；在途的按到达时间排；都没有就取消，交给巡检兜底
        val delay = when {
            accounts.any { it.travelState == "arrived" } -> 5_000L
            else -> accounts
                .filter { it.travelState == "traveling" }
                .mapNotNull { it.travelEtaAt }
                .minOrNull()
                ?.let { (it - now).coerceAtLeast(5_000L) }
        }
        scheduleTravelClaim(context, delay)
    }

    // ---------------- 闹钟与入队 ----------------

    /** 收到闹钟/广播后立刻入队一次即时任务（Receiver 里不做网络请求）。 */
    fun enqueueDailyNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<CheckInWorker>()
            .setConstraints(netConstraint())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(DAILY_NOW_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueTravelNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<TravelTickWorker>()
            .setConstraints(netConstraint())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(TRAVEL_NOW_WORK, ExistingWorkPolicy.KEEP, request)
    }

    private fun netConstraint(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    private fun setAlarm(context: Context, triggerAt: Long, action: String, requestCode: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context, action, requestCode, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        try {
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (_: SecurityException) {
            // 精确闹钟权限被收回时退回非精确，至少不会完全不触发
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } catch (_: Throwable) {
            }
        }
    }

    private fun cancelAlarm(context: Context, action: String, requestCode: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context, action, requestCode, PendingIntent.FLAG_NO_CREATE)
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    private fun pendingIntent(context: Context, action: String, requestCode: Int, flag: Int): PendingIntent? {
        val intent = Intent(context, WakeReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, requestCode, intent, flag or PendingIntent.FLAG_IMMUTABLE)
    }

    /** 距下一次「hour:minute」的毫秒数（至少 1 分钟后）。 */
    private fun delayToNext(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (next.timeInMillis <= now.timeInMillis) {
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
        return (next.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
    }
}
