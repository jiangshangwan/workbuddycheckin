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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
            .padding(bottom = 110.dp)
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

        // ---------- 签到日历 ----------
        AppCard(Modifier.padding(top = 14.dp)) {
            var monthOffset by remember { mutableIntStateOf(0) }
            val cal = remember(monthOffset) {
                Calendar.getInstance().apply {
                    add(Calendar.MONTH, monthOffset)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
            }
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) // 0-based
            val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
            val lead = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // 周一起始的前置空格

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    H2("签到日历")
                    Spacer(Modifier.weight(1f))
                    MonthBtn("‹") { monthOffset-- }
                    Text13(
                        text = "%d年%d月".format(year, month + 1),
                        modifier = Modifier.padding(horizontal = 8.dp),
                        color = WBColors.textPrimary()
                    )
                    MonthBtn("›", enabled = monthOffset < 0) { monthOffset++ }
                }

                // 星期表头
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                        Box(
                            Modifier.size(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text13(text = it, color = WBColors.textSecondary())
                        }
                    }
                }

                // 日期格子
                val today = Calendar.getInstance()
                val isCurrentMonth = monthOffset == 0
                val totalCells = ((lead + daysInMonth + 6) / 7) * 7
                for (row in 0 until totalCells / 7) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        for (col in 0 until 7) {
                            val idx = row * 7 + col
                            val day = idx - lead + 1
                            if (day in 1..daysInMonth) {
                                val dateStr = "%04d%02d%02d".format(year, month + 1, day)
                                val checked = dateStr in dashboard.checkedDates
                                val isToday = isCurrentMonth &&
                                    today.get(Calendar.YEAR) == year &&
                                    today.get(Calendar.MONTH) == month &&
                                    today.get(Calendar.DAY_OF_MONTH) == day
                                DayCell(day = day, checked = checked, isToday = isToday)
                            } else {
                                Spacer(Modifier.size(38.dp))
                            }
                        }
                    }
                }

                // 统计条
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatMini("本月", "${monthChecked(dashboard.checkedDates, year, month)} 天")
                    StatMini("连续", "${dashboard.consecutiveDays} 天")
                    StatMini("累计", "${dashboard.totalCheckinDays} 天")
                }
            }
        }

        // ---------- 账号积分 ----------
        AppCard(Modifier.padding(top = 10.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    H2("剩余积分")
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
                        text = "${dashboard.totalBalance}",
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

/** 某月签到天数。 */
private fun monthChecked(dates: Set<String>, year: Int, month: Int): Int {
    val prefix = "%04d%02d".format(year, month + 1)
    return dates.count { it.startsWith(prefix) }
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
private fun DayCell(day: Int, checked: Boolean, isToday: Boolean) {
    val base = Modifier
        .size(38.dp)
        .clip(CircleShape)
    val modifier = when {
        checked -> base.background(WBColors.accent())
        isToday -> base.border(1.5.dp, WBColors.accent(), CircleShape)
        else -> base
    }
    Box(modifier, contentAlignment = Alignment.Center) {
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
