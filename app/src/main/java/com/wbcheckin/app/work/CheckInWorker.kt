package com.wbcheckin.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wbcheckin.app.net.CheckInRunner
import com.wbcheckin.app.prefs.Settings
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** 每日定时签到的后台任务。 */
class CheckInWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        CheckInRunner.run(
            context = applicationContext,
            travel = settings.travelEnabled,
            notify = settings.notifyEnabled
        )
        return Result.success()
    }
}

/** 到点自动领奖的后台任务（自续链：领完再派，run 内会定下一次）。 */
class TravelClaimWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.travelEnabled) return Result.success()
        CheckInRunner.run(
            context = applicationContext,
            travelOnly = true,
            travel = true,
            notify = settings.notifyEnabled
        )
        return Result.success()
    }
}

/** 每日定时任务调度（WorkManager，进程/重启后自动恢复）。 */
object Scheduler {

    private const val WORK_NAME = "wb_daily_checkin"
    private const val TRAVEL_WORK = "wb_travel_claim"

    fun schedule(context: Context) {
        val s = Settings(context)
        if (!s.autoEnabled) {
            cancel(context)
            return
        }
        val request = PeriodicWorkRequestBuilder<CheckInWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayToNext(s.hour, s.minute), TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    /**
     * 定时自动领奖（自续链）：小猫到达时刻自动唤醒执行领奖+再派遣，
     * 执行完由 CheckInRunner 根据新的到达时间链上下一次。wsc/tr-1222a
     */
    fun scheduleTravelClaim(context: Context, arriveInMs: Long) {
        // 提前 30 秒唤醒；万一早到就原地等待下次链。上限 24h 兼容异常值
        val delay = (arriveInMs - 30_000L).coerceIn(60_000L, 24 * 3600_000L)
        val request = OneTimeWorkRequestBuilder<TravelClaimWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(TRAVEL_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /** 停止自动领奖链（关闭旅行自动化时调用）。 */
    fun cancelTravelChain(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(TRAVEL_WORK)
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
