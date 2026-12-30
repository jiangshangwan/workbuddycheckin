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
 * 签到执行器：MainActivity（手动）与各种 Worker（定时）共用同一套逻辑，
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
        val results: List<Sample> = coroutineScope {
            targets.map { acc ->
                async {
                    semaphore.withPermit {
                        val (msg, nextMs) = runOne(context, acc, travel, travelOnly, checkOnly)
                        // 只派小猫时不覆盖签到结果：否则「我的」页的签到状态会被旅行文案冲掉，
                        // 看起来像"今天没签到"
                        if (!checkOnly && !travelOnly) {
                            acc.lastResult = msg
                            acc.lastRunAt = System.currentTimeMillis()
                        }
                        Sample(acc, msg, nextMs)
                    }
                }
            }.awaitAll()
        }
        // 顺序回写，避免并发写配置丢数据
        store.saveResults(results.map { it.account })

        // 自续链：有在途小猫时到点自动领奖（领完 runOne 会再派遣，继续链）。
        // 手动刷新（checkOnly）也要重排——刷新往往拿到的是最新的到达时间，不排就会沿用旧闹钟。
        val nextMs = results.mapNotNull { it.nextMs }.minOrNull()
        if (travel) {
            com.wbcheckin.app.work.Scheduler.scheduleTravelClaim(context, nextMs)
        }

        // 今天真正跑过一次签到就记账，6 小时兜底巡检据此判断要不要补跑
        if (!checkOnly && !travelOnly) {
            Settings(context).apply {
                lastAutoCheckinDate = com.wbcheckin.app.work.today()
                lastAutoCheckinAt = System.currentTimeMillis()
            }
        }

        val okCount = results.count { !it.msg.contains("失败") && !it.msg.contains("失效") }
        val failCount = results.size - okCount
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val summary = if (travelOnly) {
            "派小猫巡检 ${results.size} 个账号"
        } else buildString {
            append("共 ${results.size} 个账号：成功 $okCount")
            if (failCount > 0) append("，失败 $failCount")
        }
        val detail = if (travelOnly) {
            results.joinToString("\n") { "${label(it.account)}：${describeTravel(it.account)}" }
        } else {
            results.joinToString("\n") { "${label(it.account)}：${it.msg}" }
        }

        // 数据同步（checkOnly）不写日志、不打扰；真正的运行才记账
        if (!checkOnly) {
            LogStore(context).append("[$timeStr] $summary", detail)

            if (notify) {
                val title = when {
                    travelOnly -> if (results.any { it.msg.contains("已领取") }) {
                        "派小猫：已自动领取到站奖励"
                    } else {
                        "派小猫：状态已同步"
                    }
                    failCount > 0 -> "WorkBuddy 签到：$failCount 个账号失败"
                    else -> "WorkBuddy 签到完成"
                }
                Notifier.notify(context, title, detail)
            }
        }
        summary
    }

    private data class Sample(val account: Account, val msg: String, val nextMs: Long?)

    private fun label(acc: Account): String = acc.label.ifBlank { acc.domain }

    /** 旅行结果的简短描述（用回写后的账号字段，比原始 message 更适合列表展示）。 */
    private fun describeTravel(acc: Account): String {
        val state = when (acc.travelState) {
            "traveling" -> "旅行中"
            "arrived" -> "待领取"
            "idle" -> if (acc.travelDailyLimited) "空闲(今日已派满)" else "空闲(可派遣)"
            else -> "未同步"
        }
        val loc = acc.travelLocation?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: ""
        return "$state$loc"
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
            // 领到奖励后立刻刷新余额，否则看板上"剩余可用积分"不动，用户会以为没领到
            if (t.claimed && !checkOnly) {
                WorkBuddyClient.queryResourceBalance(acc)?.let { acc.balance = it }
            }
        }
        return parts.joinToString("；") to nextMs
    }
}
