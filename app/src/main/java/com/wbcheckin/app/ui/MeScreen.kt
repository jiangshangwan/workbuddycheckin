package com.wbcheckin.app.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.util.JwtUtil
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
                    summary = "到点自动执行，App 未打开也会运行",
                    checked = autoEnabled,
                    onCheckedChange = onToggleAuto
                )
                SettingDivider()
                TimeRow(hour = hour, minute = minute, enabled = autoEnabled, onSetTime = onSetTime)
                SettingDivider()
                SettingRow(
                    title = "自动派小猫旅行",
                    summary = "到点自动领奖、循环派遣",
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
