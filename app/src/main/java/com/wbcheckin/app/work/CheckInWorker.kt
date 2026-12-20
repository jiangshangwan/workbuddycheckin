package com.wbcheckin.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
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

/** 每日定时任务调度（WorkManager，进程/重启后自动恢复）。 */
object Scheduler {

    private const val WORK_NAME = "wb_daily_checkin"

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
