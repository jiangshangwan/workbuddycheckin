package com.wbcheckin.app.ui

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.prefs.Settings
import com.wbcheckin.app.util.JwtUtil
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Text

/** 我的：账号管理 + 定时设置 + 关于。 */
@Composable
fun MeScreen(
    accounts: List<Account>,
    autoEnabled: Boolean,
    hour: Int,
    minute: Int,
    travelEnabled: Boolean,
    notifyEnabled: Boolean,
    onToggleAccount: (Account, Boolean) -> Unit,
    onEditAccount: (Account) -> Unit,
    onDeleteAccount: (Account) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenLogs: () -> Unit,
    onToggleAuto: (Boolean) -> Unit,
    onSetTime: (Int, Int) -> Unit,
    onToggleTravel: (Boolean) -> Unit,
    onToggleNotify: (Boolean) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 132.dp)
    ) {
        H1("我的")

        // 添加账号入口
        AppCard(Modifier.padding(top = 16.dp), onClick = onOpenLogin) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(WBColors.accent().copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("📱", fontSize = 20.sp)
                }
                Column(Modifier.padding(start = 12.dp)) {
                    BodyText("扫码登录添加账号")
                    Text13("微信扫码 / QQ / 手机号，自动抓取凭证", Modifier.padding(top = 2.dp))
                }
            }
        }

        // 账号列表
        SectionLabel("我的账号（${accounts.size}）")
        if (accounts.isEmpty()) {
            AppCard {
                Text13("还没有账号，点上面「扫码登录」添加一个")
            }
        }
        accounts.forEach { acc ->
            AppCard(
                Modifier.padding(top = 8.dp),
                onClick = { onEditAccount(acc) },
                onLongPress = { onDeleteAccount(acc) }
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val name = acc.label.ifBlank { "账号" }
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(WBColors.accent().copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = name.take(1).uppercase(),
                                color = WBColors.accent(),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(
                            Modifier
                                .padding(start = 12.dp)
                                .weight(1f)
                        ) {
                            Text(
                                text = name,
                                color = WBColors.textPrimary(),
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = acc.domain + when {
                                    acc.token.isBlank() && !acc.sessionCookie.isNullOrBlank() -> " · 会话登录"
                                    else -> " · ${JwtUtil.mask(acc.token)}"
                                },
                                modifier = Modifier.padding(top = 2.dp),
                                color = WBColors.textSecondary(),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        WBSwitch(
                            checked = acc.enabled,
                            onCheckedChange = { onToggleAccount(acc, it) }
                        )
                    }
                    val status = acc.lastResult.ifBlank { "尚未运行" }
                    val color = when {
                        status.contains("失败") || status.contains("异常") -> WBColors.error()
                        status.contains("失效") || status.contains("过期") -> WBColors.warn()
                        status.contains("成功") || status.contains("已签") -> WBColors.success()
                        else -> WBColors.textSecondary()
                    }
                    Text(
                        text = status.replace("\n", " "),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        color = color,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        acc.balance?.let { Chip("剩余 $it", WBColors.accent()) }
                        acc.streakDays?.let { Chip("连续 $it 天", WBColors.textSecondary()) }
                    }
                }
            }
        }

        // 定时设置
        SectionLabel("定时与通知")
        AppCard {
            Column {
                SettingRow(
                    title = "每日自动签到",
                    summary = "闹钟准点唤醒，错过的当天自动补跑",
                    checked = autoEnabled,
                    onCheckedChange = onToggleAuto
                )
                SettingDivider()
                TimeRow(hour = hour, minute = minute, enabled = autoEnabled, onSetTime = onSetTime)
                SettingDivider()
                SettingRow(
                    title = "自动派小猫旅行",
                    summary = "到站即自动领取奖励并继续派遣",
                    checked = travelEnabled,
                    onCheckedChange = onToggleTravel
                )
                SettingDivider()
                SettingRow(
                    title = "完成后发通知",
                    summary = null,
                    checked = notifyEnabled,
                    onCheckedChange = onToggleNotify
                )
                SettingDivider()
                ScheduleFooter(autoEnabled = autoEnabled, travelEnabled = travelEnabled)
                SettingDivider()
                BackgroundPermissionRow()
            }
        }

        // 日志
        SectionLabel("其他")
        AppCard(onClick = onOpenLogs) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BodyText("运行日志")
                Spacer(Modifier.weight(1f))
                Text13("最近 200 条 ›")
            }
        }

        // 关于
        SectionLabel("作者")
        AppCard {
            Column {
                BodyText("WorkBuddy 签到助手 v2.0")
                Text13(
                    "Token 只保存在本机（加密存储），不会上传。" +
                        "请只对自己的账号使用，多账号自动签到有风控风险。",
                    Modifier.padding(top = 6.dp)
                )
                AuthorLinks()
            }
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BodyText(title)
            if (summary != null) Text13(summary, Modifier.padding(top = 2.dp))
        }
        WBSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(WBColors.textSecondary().copy(alpha = 0.10f))
    )
}

@Composable
private fun TimeRow(hour: Int, minute: Int, enabled: Boolean, onSetTime: (Int, Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BodyText("执行时间")
            Text13("24 小时制", Modifier.padding(top = 2.dp))
        }
        Stepper(
            value = hour,
            range = 0..23,
            enabled = enabled,
            onChange = { onSetTime(it, minute) }
        )
        Text(":", color = WBColors.textPrimary(), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Stepper(
            value = minute,
            range = 0..59,
            enabled = enabled,
            onChange = { onSetTime(hour, it) }
        )
    }
}

@Composable
private fun Stepper(value: Int, range: IntRange, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepBtn("−", enabled) {
            onChange(if (value - 1 < range.first) range.last else value - 1)
        }
        Text(
            text = "%02d".format(value),
            modifier = Modifier.padding(horizontal = 6.dp),
            color = if (enabled) WBColors.textPrimary() else WBColors.textSecondary(),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        StepBtn("+", enabled) {
            onChange(if (value + 1 > range.last) range.first else value + 1)
        }
    }
}

@Composable
private fun StepBtn(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(WBColors.textSecondary().copy(alpha = 0.12f))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = WBColors.textPrimary(), fontSize = 16.sp)
    }
}

@Composable
private fun AuthorLinks() {
    val uriHandler = LocalUriHandler.current
    Row(
        Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LinkText("微博") { uriHandler.openUri("https://weibo.com/u/3725737792") }
        LinkText("酷安") { uriHandler.openUri("https://www.coolapk.com/u/3019478") }
        LinkText("GitHub") { uriHandler.openUri("https://github.com/jiangshangwan") }
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier.clickable { onClick() },
        color = WBColors.accent(),
        fontSize = 13.sp
    )
}

// ---------------- 定时任务的可观测状态 + 后台权限 ----------------

/**
 * 把"上次什么时候真正跑了、下次什么时候会醒"摊开给用户看。
 * 自动任务最大的坑是"看起来没跑"，有时间戳才能判断到底是没跑还是跑了没效果。
 */
@Composable
private fun ScheduleFooter(autoEnabled: Boolean, travelEnabled: Boolean) {
    val ctx = LocalContext.current
    val s = remember { Settings(ctx.applicationContext) }
    val accounts = remember { AccountStore(ctx.applicationContext).loadAll() }

    val lastAt = s.lastAutoCheckinAt
    val nextAt = s.nextDailyWakeAt
    val eta = accounts
        .filter { it.enabled && it.travelState == "traveling" }
        .mapNotNull { it.travelEtaAt }
        .minOrNull()

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Text13(
            text = when {
                !autoEnabled -> "自动签到已关闭"
                lastAt <= 0L -> "上次自动签到：暂无记录（到点跑过一次后显示在这里）"
                else -> "上次自动签到 ${fmtDateTime(lastAt)} · 下次 ${fmtDateTime(nextAt)}"
            }
        )
        Text13(
            text = when {
                !travelEnabled -> "自动派小猫已关闭"
                eta == null -> "暂无在途小猫，出发后会在这里显示到站时间"
                else -> "小猫预计 ${fmtClock(eta)} 到站，到站后自动领取奖励"
            },
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/** 后台运行权限：精确闹钟 + 电池优化白名单，缺一个都可能导致定时任务被系统掐掉。 */
@Composable
private fun BackgroundPermissionRow() {
    val ctx = LocalContext.current
    val batteryOk = remember { isBatteryUnrestricted(ctx) }
    val exactOk = remember { canExactAlarm(ctx) }
    val ok = batteryOk && exactOk

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .clickable { openBackgroundSettings(ctx, batteryOk, exactOk) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BodyText("后台运行权限")
            Text13(
                text = when {
                    ok -> "精确闹钟已允许，电池优化已忽略"
                    !exactOk && !batteryOk -> "精确闹钟未允许、电池优化未忽略，点此授权"
                    !exactOk -> "精确闹钟未允许，点此授权"
                    else -> "电池优化未忽略，点此授权"
                },
                modifier = Modifier.padding(top = 2.dp),
                color = if (ok) WBColors.textSecondary() else WBColors.warn()
            )
        }
        Text(
            text = if (ok) "已就绪" else "去设置",
            color = if (ok) WBColors.textSecondary() else WBColors.accent(),
            fontSize = 14.sp
        )
    }
}

private fun isBatteryUnrestricted(ctx: Context): Boolean {
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(ctx.packageName)
}

private fun canExactAlarm(ctx: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
    return am.canScheduleExactAlarms()
}

/** 按"谁没授权就先修谁"的顺序跳系统设置，最后兜底到应用详情页（小米的自启动管理在这里面）。 */
private fun openBackgroundSettings(ctx: Context, batteryOk: Boolean, exactOk: Boolean) {
    val pkg = ctx.packageName
    val targets = mutableListOf<Intent>()
    if (!batteryOk) {
        targets.add(
            Intent(
                AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$pkg")
            )
        )
    }
    if (!exactOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        targets.add(
            Intent(
                AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:$pkg")
            )
        )
    }
    targets.add(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    // 小米/红米的自启动管理页（存在就优先于应用详情页）
    targets.add(
        (targets.size - 1).coerceAtLeast(0),
        Intent().setComponent(
            android.content.ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
        )
    )
    for (intent in targets) {
        try {
            ctx.startActivity(intent)
            return
        } catch (_: Throwable) {
            try {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Throwable) {
                // 换下一个候选
            }
        }
    }
}

private fun fmtDateTime(ms: Long): String =
    if (ms <= 0L) "—" else SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))

private fun fmtClock(ms: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
