package com.wbcheckin.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.net.CheckInRunner
import com.wbcheckin.app.prefs.Settings

/**
 * 到点执行的每日签到（闹钟触发后入队的即时任务）。
 * 跑完立刻把明天的闹钟排上，闹钟链自己续下去，不依赖 WorkManager 的周期精度。
 */
class CheckInWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.autoEnabled) return Result.success()
        CheckInRunner.run(
            context = applicationContext,
            travel = settings.travelEnabled,
            notify = settings.notifyEnabled
        )
        settings.lastAutoCheckinAt = System.currentTimeMillis()
        settings.lastAutoCheckinDate = today()
        // 自续：排下一次闹钟（无论成功失败都要排，否则链就断了）
        Scheduler.scheduleDaily(applicationContext)
        return Result.success()
    }
}

/**
 * 签到兜底巡检（每 6 小时）：只在「今天已过设定时刻、但今天还没成功跑过」时才真正签到。
 * 闹钟在 Doze、省电策略、被系统掐掉等情况下失效时，靠它把当天的签到补上。
 */
class DailyCatchupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.autoEnabled) return Result.success()
        if (!settings.passedToday()) return Result.success()
        if (settings.lastAutoCheckinDate == today()) return Result.success()
        CheckInRunner.run(
            context = applicationContext,
            travel = settings.travelEnabled,
            notify = settings.notifyEnabled
        )
        settings.lastAutoCheckinAt = System.currentTimeMillis()
        settings.lastAutoCheckinDate = today()
        Scheduler.scheduleDaily(applicationContext)
        return Result.success()
    }
}

/**
 * 小猫到站后领奖（闹钟触发后入队的即时任务）。
 * 领完 run 内会再派遣并排出下一个闹钟，形成"到达即领、领完再派"的自续链。
 */
class TravelTickWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.travelEnabled) return Result.success()
        CheckInRunner.run(
            context = applicationContext,
            travelOnly = true,
            travel = true,
            notify = settings.notifyEnabled
        )
        settings.lastTravelSweepAt = System.currentTimeMillis()
        return Result.success()
    }
}

/**
 * 旅行兜底巡检（每 15 分钟）。被唤醒后先看本地状态判断要不要真发请求：
 *   - 有猫已到站、或快到站 → 立刻查（正常走闹钟时这里基本是空转）
 *   - 否则最多每小时联网确认一次，避免一天几十次无意义请求
 */
class TravelWatchWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.travelEnabled) return Result.success()

        val accounts = AccountStore(applicationContext).loadAll().filter { it.enabled }
        if (accounts.isEmpty()) return Result.success()

        val now = System.currentTimeMillis()
        val urgent = accounts.any { a ->
            val eta = a.travelEtaAt
            a.travelState == "arrived" ||
                (a.travelState == "traveling" && eta != null && now >= eta - 60_000L)
        }
        if (!urgent && now - settings.lastTravelSweepAt < 60 * 60 * 1000L) {
            return Result.success()
        }

        CheckInRunner.run(
            context = applicationContext,
            travelOnly = true,
            travel = true,
            notify = settings.notifyEnabled
        )
        settings.lastTravelSweepAt = System.currentTimeMillis()
        return Result.success()
    }
}

internal fun today(): String =
    java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
