package com.wbcheckin.app.ui

import android.content.Context
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.data.CheckinStore
import com.wbcheckin.app.data.LogStore
import com.wbcheckin.app.prefs.Settings
import com.wbcheckin.app.util.JwtUtil
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 单账号积分条目。 */
data class AccountScore(
    val id: String,
    val label: String,
    val balance: String?,
    val streakDays: String?,
    val enabled: Boolean
)

/** 主页数据看板的统计快照。 */
data class Dashboard(
    val totalAccounts: Int,
    val enabledAccounts: Int,
    val todaySuccess: Int,
    val todayFailed: Int,
    val todayPending: Int,
    val expiringSoon: Int,
    val expired: Int,
    val traveling: Int,
    /** 签到过的日期集合（yyyyMMdd） */
    val checkedDates: Set<String>,
    /** 连续签到天数 */
    val consecutiveDays: Int,
    /** 累计签到天数 */
    val totalCheckinDays: Int,
    /** 每个账号积分（按启用 + 积分降序） */
    val scores: List<AccountScore>,
    /** 积分合计 */
    val totalBalance: Long,
    val recentLogs: List<LogStore.Entry>,
    val autoEnabled: Boolean,
    val nextRunText: String
)

object Stats {

    private const val DAY_MS = 24L * 3600 * 1000

    fun build(context: Context): Dashboard {
        val accounts = AccountStore(context).loadAll()
        val settings = Settings(context)
        val logs = LogStore(context).loadAll()
        val calendar = CheckinStore(context)

        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        var success = 0
        var failed = 0
        var pending = 0
        var expiring = 0
        var expired = 0
        var traveling = 0

        val now = System.currentTimeMillis()
        accounts.forEach { acc ->
            val exp = JwtUtil.expMillis(acc.token)
            when {
                exp == null -> Unit
                exp < now -> expired++
                exp - now < 7 * DAY_MS -> expiring++
            }

            if (acc.lastResult.contains("旅行中")) traveling++

            if (acc.enabled) {
                if (acc.lastRunAt >= todayStart) {
                    val bad = acc.lastResult.contains("失败") ||
                        acc.lastResult.contains("失效") ||
                        acc.lastResult.contains("异常")
                    if (bad) failed++ else success++
                } else {
                    pending++
                }
            }
        }

        val scores = accounts
            .map {
                AccountScore(
                    id = it.id,
                    label = it.label.ifBlank { it.domain },
                    balance = it.balance,
                    streakDays = it.streakDays,
                    enabled = it.enabled
                )
            }
            .sortedWith(
                compareByDescending<AccountScore> { it.balance?.toLongOrNull() ?: -1L }
                    .thenBy { it.label }
            )

        val totalBalance = accounts.sumOf { it.balance?.toLongOrNull() ?: 0L }

        return Dashboard(
            totalAccounts = accounts.size,
            enabledAccounts = accounts.count { it.enabled },
            todaySuccess = success,
            todayFailed = failed,
            todayPending = pending,
            expiringSoon = expiring,
            expired = expired,
            traveling = traveling,
            checkedDates = calendar.checkedDates(),
            consecutiveDays = calendar.consecutiveDays(),
            totalCheckinDays = calendar.totalDays(),
            scores = scores,
            totalBalance = totalBalance,
            recentLogs = logs.take(5),
            autoEnabled = settings.autoEnabled,
            nextRunText = if (settings.autoEnabled) {
                "每日 %02d:%02d".format(settings.hour, settings.minute)
            } else {
                "已关闭"
            }
        )
    }

    fun logTime(time: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(time))
}
