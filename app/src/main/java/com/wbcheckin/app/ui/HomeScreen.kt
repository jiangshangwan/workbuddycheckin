package com.wbcheckin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text

/**
 * 主页：签到日历 + 账号积分榜 + 快捷操作 + 最近动态。
 */
@Composable
fun HomeScreen(
    dashboard: Dashboard,
    running: Boolean,
    refreshing: Boolean,
    onRun: (travel: Boolean, travelOnly: Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenLogs: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 132.dp)
    ) {
        val hour = SimpleDateFormat("H", Locale.getDefault()).format(Date()).toIntOrNull() ?: 9
        val greeting = when {
            hour < 6 -> "夜深了"
            hour < 12 -> "早上好"
            hour < 18 -> "下午好"
            else -> "晚上好"
        }
        H1(greeting)
        Text13(
            text = SimpleDateFormat("yyyy年M月d日 EEEE", Locale.getDefault()).format(Date()) +
                " · 下次自动运行 ${dashboard.nextRunText}",
            modifier = Modifier.padding(top = 4.dp)
        )

        // ---------- 快捷操作 ----------
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PillButton(
                text = if (running) "运行中…" else "一键全跑",
                modifier = Modifier.weight(1f),
                enabled = !running
            ) { onRun(true, false) }
            PillButton(
                text = "仅签到",
                modifier = Modifier.weight(1f),
                primary = false,
                enabled = !running
            ) { onRun(false, false) }
            PillButton(
                text = "派小猫",
                modifier = Modifier.weight(1f),
                primary = false,
                enabled = !running
            ) { onRun(true, true) }
        }

        // ---------- 签到日历（只看一周） ----------
        AppCard(Modifier.padding(top = 14.dp)) {
            var weekOffset by remember { mutableIntStateOf(0) }
            val weekDays = remember(weekOffset) { buildWeek(weekOffset) }
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    H2("签到日历")
                    Spacer(Modifier.weight(1f))
                    MonthBtn("‹") { weekOffset-- }
                    MonthBtn("›", enabled = weekOffset < 0) { weekOffset++ }
                }
                Text13(
                    text = weekLabel(weekDays, weekOffset),
                    modifier = Modifier.padding(top = 4.dp)
                )

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    weekDays.forEach { d ->
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text13(text = d.weekLetter, color = WBColors.textSecondary())
                            WeekCell(
                                day = d.day,
                                checked = d.date in dashboard.checkedDates,
                                isToday = d.isToday,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }

                // 统计条
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatMini("本周", "${weekDays.count { it.date in dashboard.checkedDates }} 天")
                    StatMini("连续", "${dashboard.consecutiveDays} 天")
                    StatMini("累计", "${dashboard.totalCheckinDays} 天")
                }
            }
        }

        // ---------- 账号积分 ----------
        AppCard(Modifier.padding(top = 10.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    H2("剩余可用积分")
                    Spacer(Modifier.weight(1f))
                    BasicLink(if (refreshing) "刷新中…" else "刷新数据") {
                        if (!refreshing) onRefresh()
                    }
                }
                Row(
                    Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = dashboard.totalBalance,
                        color = WBColors.accent(),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text13(
                        text = " 剩余合计（${dashboard.scores.size} 个账号）",
                        modifier = Modifier.padding(bottom = 5.dp, start = 4.dp)
                    )
                }

                if (dashboard.scores.isEmpty()) {
                    Text13(
                        text = "暂无数据，点「一键全跑」或「刷新数据」后显示",
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                dashboard.scores.forEachIndexed { index, s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = if (index == 0) 12.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(WBColors.accent().copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = s.label.take(1).uppercase(),
                                color = WBColors.accent(),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(
                            Modifier
                                .padding(start = 10.dp)
                                .weight(1f)
                        ) {
                            Text(
                                text = s.label,
                                color = if (s.enabled) WBColors.textPrimary()
                                else WBColors.textSecondary(),
                                fontSize = 14.sp
                            )
                            s.streakDays?.let {
                                Text13("连续 $it 天", Modifier.padding(top = 1.dp))
                            }
                        }
                        Text(
                            text = s.balance ?: "—",
                            color = WBColors.textPrimary(),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text13(" 剩余", Modifier.padding(start = 3.dp))
                    }
                }
            }
        }

        // ---------- 派小猫旅行看板 ----------
        AppCard(Modifier.padding(top = 10.dp)) {
            // 每 20 秒刷一次时间，让「剩余 xx」倒计时自己走
            var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
            LaunchedEffect(dashboard.travels) {
                while (true) {
                    nowMs = System.currentTimeMillis()
                    delay(20_000)
                }
            }
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    H2("派小猫旅行")
                    Spacer(Modifier.weight(1f))
                    BasicLink(if (refreshing) "刷新中…" else "刷新状态") {
                        if (!refreshing) onRefresh()
                    }
                }

                val travelingCounts = dashboard.travels.count { it.state == "traveling" }
                val arrivedCounts = dashboard.travels.count { it.state == "arrived" }
                val limitedCounts = dashboard.travels.count {
                    it.state == "idle" && it.dailyLimited
                }
                val idleCounts = dashboard.travels.count {
                    it.state == "idle" && !it.dailyLimited
                }
                Text13(
                    text = when {
                        dashboard.travels.isEmpty() -> "还没有账号，登录后即可查看小猫旅行"
                        travelingCounts + arrivedCounts + idleCounts + limitedCounts == 0 ->
                            "尚未同步旅行状态，点右上角刷新"
                        else -> buildString {
                            append("旅行中 $travelingCounts")
                            append(" · 待领取 $arrivedCounts")
                            append(" · 可派 $idleCounts")
                            append(" · 今日已派满 $limitedCounts")
                        }
                    },
                    modifier = Modifier.padding(top = 6.dp)
                )

                dashboard.travels.forEachIndexed { index, t ->
                    TravelRow(
                        travel = t,
                        nowMs = nowMs,
                        modifier = Modifier.padding(top = if (index == 0) 12.dp else 12.dp)
                    )
                }
            }
        }

        // ---------- 最近动态 ----------
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("最近动态")
            Spacer(Modifier.weight(1f))
            BasicLink("全部日志 ›", onOpenLogs)
        }
        if (dashboard.recentLogs.isEmpty()) {
            AppCard(Modifier.padding(top = 4.dp)) {
                Text13("还没有运行记录")
            }
        } else {
            dashboard.recentLogs.take(3).forEach { entry ->
                AppCard(Modifier.padding(top = 8.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BodyText(entry.title)
                            Spacer(Modifier.weight(1f))
                            Text13(Stats.logTime(entry.time))
                        }
                        if (entry.detail.isNotBlank()) {
                            Text13(
                                text = entry.detail.replace("\n", " ｜ "),
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

/** 某周的一天。 */
private data class WeekDay(
    val date: String,
    val day: Int,
    val month: Int,
    val weekLetter: String,
    val isToday: Boolean
)

private val WEEK_LETTERS = listOf("一", "二", "三", "四", "五", "六", "日")

/** 生成 offset 周（0 = 本周，-1 = 上周，1 = 下周）的 7 天，周一起始。 */
private fun buildWeek(offset: Int): List<WeekDay> {
    val today = Calendar.getInstance()
    val start = (today.clone() as Calendar).apply {
        val dow = get(Calendar.DAY_OF_WEEK) // 1 = 周日
        val back = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
        add(Calendar.DAY_OF_YEAR, -back + offset * 7)
    }
    return (0 until 7).map { i ->
        val c = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, i) }
        WeekDay(
            date = "%04d%02d%02d".format(
                c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH)
            ),
            day = c.get(Calendar.DAY_OF_MONTH),
            month = c.get(Calendar.MONTH) + 1,
            weekLetter = WEEK_LETTERS[i],
            isToday = c.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                c.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
        )
    }
}

private fun weekLabel(days: List<WeekDay>, offset: Int): String {
    val prefix = when (offset) {
        0 -> "本周"
        -1 -> "上周"
        1 -> "下周"
        else -> if (offset < 0) "${-offset} 周前" else "${offset} 周后"
    }
    val first = days.first()
    val last = days.last()
    return "$prefix · ${first.month}月${first.day}日 – ${last.month}月${last.day}日"
}

@Composable
private fun WeekCell(day: Int, checked: Boolean, isToday: Boolean, modifier: Modifier = Modifier) {
    val base = modifier
        .size(36.dp)
        .clip(CircleShape)
    val cellModifier = when {
        checked -> base.background(WBColors.accent())
        isToday -> base.border(1.5.dp, WBColors.accent(), CircleShape)
        else -> base.background(WBColors.textSecondary().copy(alpha = 0.08f))
    }
    Box(cellModifier, contentAlignment = Alignment.Center) {
        Text(
            text = "$day",
            color = when {
                checked -> Color.White
                isToday -> WBColors.accent()
                else -> WBColors.textPrimary()
            },
            fontSize = 13.sp,
            fontWeight = if (checked || isToday) FontWeight.Bold else FontWeight.Normal
        )
    }
}

/** 一行小猫旅行状态。 */
@Composable
private fun TravelRow(travel: TravelInfo, nowMs: Long, modifier: Modifier = Modifier) {
    val eta = travel.etaAt
    val traveling = travel.state == "traveling" && eta != null && eta > nowMs
    val arrived = travel.state == "arrived" || (travel.state == "traveling" && eta != null && eta <= nowMs)
    val idle = travel.state == "idle"
    val limited = idle && travel.dailyLimited
    val color = when {
        arrived -> WBColors.warn()
        traveling -> WBColors.accent()
        limited -> WBColors.warn()
        idle -> WBColors.success()
        else -> WBColors.textSecondary()
    }
    val chipText = when {
        !travel.enabled -> "已停用"
        arrived -> "待领取"
        traveling -> "旅行中"
        limited -> "今日已派满"
        idle -> "可派遣"
        else -> "未同步"
    }
    val detail = when {
        !travel.enabled -> "账号已停用，不参与自动运行"
        arrived -> "已到${travel.location?.let { "达 $it" } ?: "达"}，等待领取奖励"
        traveling -> "前往 ${travel.location ?: "未知地点"} · " +
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(eta)) +
            " 到达 · 剩余 ${remainText(eta - nowMs)}"
        limited -> "今日派遣次数已用完，明天自动恢复"
        idle -> "空闲可派遣，下次运行会自动派出"
        else -> "尚未同步旅行状态"
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "🐱", fontSize = 15.sp)
        }
        Column(
            Modifier
                .padding(start = 10.dp)
                .weight(1f)
        ) {
            Text(
                text = travel.label,
                color = if (travel.enabled) WBColors.textPrimary() else WBColors.textSecondary(),
                fontSize = 14.sp
            )
            Text13(text = detail, modifier = Modifier.padding(top = 2.dp))
        }
        Chip(text = chipText, color = color, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun remainText(ms: Long): String {
    val totalMin = ms / 60000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}小时${m}分" else "${m}分钟"
}

@Composable
private fun MonthBtn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(WBColors.textSecondary().copy(alpha = 0.12f))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) WBColors.textPrimary() else WBColors.textSecondary(),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun StatMini(label: String, value: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = value,
            color = WBColors.textPrimary(),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text13(" $label", Modifier.padding(bottom = 1.dp))
    }
}

@Composable
private fun BasicLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        color = WBColors.accent(),
        fontSize = 13.sp
    )
}
