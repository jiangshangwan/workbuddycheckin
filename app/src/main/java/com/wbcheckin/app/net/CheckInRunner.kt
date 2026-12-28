package com.wbcheckin.app.net

import android.content.Context
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.data.LogStore
import com.wbcheckin.app.prefs.Settings
import com.wbcheckin.app.util.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 签到执行器：MainActivity（手动）与 CheckInWorker（定时）共用同一套逻辑，
 * 不存在两套代码走偏。
 */
object CheckInRunner {

    private const val MAX_CONCURRENCY = 4

    /**
     * 对启用账号执行签到（可选派小猫旅行）。
     *
     * @param accountIds 为空表示全部启用账号
     * @param travel     是否执行派小猫闭环
     * @param travelOnly 只派小猫（跳过签到）
     * @param checkOnly  只查状态（只读，不领取）
     * @return 摘要文本
     */
    suspend fun run(
        context: Context,
        accountIds: List<String>? = null,
        travel: Boolean = true,
        travelOnly: Boolean = false,
        checkOnly: Boolean = false,
        notify: Boolean = true
    ): String = withContext(Dispatchers.IO) {
        val store = AccountStore(context)
        val targets = store.loadAll().filter { it.enabled && (accountIds == null || it.id in accountIds) }
        if (targets.isEmpty()) return@withContext "没有可运行的启用账号"

        val semaphore = Semaphore(MAX_CONCURRENCY)
        val results: List<Pair<Account, Long?>> = coroutineScope {
            targets.map { acc ->
                async {
                    semaphore.withPermit {
                        val (msg, nextMs) = runOne(context, acc, travel, travelOnly, checkOnly)
                        if (!checkOnly) {
                            acc.lastResult = msg
                            acc.lastRunAt = System.currentTimeMillis()
                        }
                        acc to nextMs
                    }
                }
            }.awaitAll()
        }
        // 顺序回写，避免并发写配置丢数据
        store.saveResults(results.map { it.first })

        // 自续链：有在途小猫时定时到点自动领奖（领完 runOne 会再派遣，继续链）
        val nextMs = results.mapNotNull { it.second }.minOrNull()
        if (travel && !checkOnly && nextMs != null) {
            com.wbcheckin.app.work.Scheduler.scheduleTravelClaim(context, nextMs)
        }

        val okCount = results.count {
            !it.first.lastResult.contains("失败") && !it.first.lastResult.contains("失效")
        }
        val failCount = results.size - okCount
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val summary = buildString {
            append("共 ${results.size} 个账号：成功 $okCount")
            if (failCount > 0) append("，失败 $failCount")
        }
        val detail = results.joinToString("\n") { "${it.first.label.ifBlank { it.first.domain }}：${it.first.lastResult}" }

        // 数据同步（checkOnly）不写日志、不打扰；真正的运行才记账
        if (!checkOnly) {
            LogStore(context).append("[$timeStr] $summary", detail)

            if (notify) {
                val title = if (failCount > 0) "WorkBuddy 签到：$failCount 个账号失败"
                else "WorkBuddy 签到完成"
                Notifier.notify(context, title, detail)
            }
        }
        summary
    }

    private fun runOne(
        context: Context,
        acc: Account,
        travel: Boolean,
        travelOnly: Boolean,
        checkOnly: Boolean
    ): Pair<String, Long?> {
        val parts = mutableListOf<String>()
        var nextMs: Long? = null
        if (!travelOnly) {
            val r = WorkBuddyClient.checkIn(acc, checkOnly)
            parts.add(r.message)
            // 看板数据回写：剩余可用积分（data.TotalCredits，取不到就清空，不保留旧值/累计值）/ 连续天数 / 签到日历
            val balance = WorkBuddyClient.queryResourceBalance(acc)
            acc.balance = balance
            if (balance == null) parts.add("余额未取到（${WorkBuddyClient.lastBalanceProbe}）")
            r.streakDays?.let { acc.streakDays = it }
            val checkedToday = r.todayCheckedIn == true ||
                r.state == WorkBuddyClient.CheckState.SIGNED ||
                r.state == WorkBuddyClient.CheckState.ALREADY
            if (checkedToday) {
                val today = com.wbcheckin.app.data.CheckinStore.today()
                acc.lastCheckinDate = today
                com.wbcheckin.app.data.CheckinStore(context).markChecked(today, acc.id)
            }
        }
        if (travel) {
            // 只查状态时用 readOnly 拉一次旅行状态，供首页看板展示，不做领取/派遣
            val t = WorkBuddyClient.travelAuto(acc, readOnly = checkOnly)
            parts.add(t.message)
            nextMs = t.nextArriveMs
            if (t.state != null) {
                acc.travelState = t.state
                acc.travelLocation = t.location
                acc.travelEtaAt = t.etaAt
                acc.travelDailyLimited = t.dailyLimited
                acc.travelUpdatedAt = System.currentTimeMillis()
            }
        }
        return parts.joinToString("；") to nextMs
    }
}
