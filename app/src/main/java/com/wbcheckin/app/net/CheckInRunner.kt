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
        val results: List<Account> = coroutineScope {
            targets.map { acc ->
                async {
                    semaphore.withPermit {
                        acc to runOne(acc, travel, travelOnly, checkOnly)
                    }
                }
            }.awaitAll().map { (acc, msg) ->
                acc.lastResult = msg
                acc.lastRunAt = System.currentTimeMillis()
                acc
            }
        }
        // 顺序回写，避免并发写配置丢数据
        store.saveResults(results)

        val okCount = results.count { !it.lastResult.contains("失败") && !it.lastResult.contains("失效") }
        val failCount = results.size - okCount
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val summary = buildString {
            append("共 ${results.size} 个账号：成功 $okCount")
            if (failCount > 0) append("，失败 $failCount")
        }
        val detail = results.joinToString("\n") { "${it.label.ifBlank { it.domain }}：${it.lastResult}" }

        LogStore(context).append("[$timeStr] $summary", detail)

        if (notify) {
            val title = if (failCount > 0) "WorkBuddy 签到：$failCount 个账号失败"
            else "WorkBuddy 签到完成"
            Notifier.notify(context, title, detail)
        }
        summary
    }

    private fun runOne(acc: Account, travel: Boolean, travelOnly: Boolean, checkOnly: Boolean): String {
        val parts = mutableListOf<String>()
        if (!travelOnly) {
            val r = WorkBuddyClient.checkIn(acc, checkOnly)
            parts.add(r.message)
        }
        if (travel && !checkOnly) {
            parts.add(WorkBuddyClient.travelAuto(acc).message)
        }
        return parts.joinToString("；")
    }
}
