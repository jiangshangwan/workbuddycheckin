package com.wbcheckin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wbcheckin.app.data.Account
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField

/**
 * 自绘圆角弹窗。
 *
 * 不用 miuix 的 WindowDialog：它在 Compose Multiplatform 1.13 + navigationevent 1.2
 * 组合下，弹窗子组合里没有 LocalNavigationEventDispatcherOwner，内部注册返回手势时
 * 直接抛 IllegalStateException，表现为点账号就闪退。
 */
@Composable
private fun CardDialog(
    title: String,
    summary: String? = null,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val interaction = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    interactionSource = interaction,
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(horizontal = 20.dp, vertical = 24.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(WBColors.card())
                    .clickable(
                        interactionSource = interaction,
                        indication = null
                    ) { }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Text(
                    text = title,
                    color = WBColors.textPrimary(),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                if (summary != null) {
                    Text13(text = summary, modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(14.dp))
                content()
            }
        }
    }
}

/**
 * 账号编辑弹窗（TextField 用 miuix，外壳自绘）。
 * 只支持编辑已有账号——添加统一走扫码登录。
 */
@Composable
fun AccountDialog(
    account: Account,
    onSave: (Account) -> Unit,
    onDelete: (Account) -> Unit,
    onDismiss: () -> Unit
) {
    CardDialog(
        title = "编辑账号",
        onDismiss = onDismiss
    ) {
        key(account.id) {
            val labelState = rememberTextFieldState(initialText = account.label)
            val tokenState = rememberTextFieldState(initialText = account.token)
            val domainState = rememberTextFieldState(initialText = account.domain)
            val locationState =
                rememberTextFieldState(initialText = account.locationId?.toString() ?: "")
            var enabled by remember { mutableStateOf(account.enabled) }

            Column {
                TextField(state = labelState, label = "备注名", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                val cookieOnly =
                    account.token.isBlank() && !account.sessionCookie.isNullOrBlank()
                if (!cookieOnly) {
                    TextField(
                        state = tokenState,
                        label = "Access Token（JWT）",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                }
                TextField(state = domainState, label = "接口域名", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                TextField(
                    state = locationState,
                    label = "派小猫固定地点 ID（留空 = 随机）",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(text = "启用该账号", modifier = Modifier.weight(1f))
                    WBSwitch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PillButton(
                        text = "删除该账号",
                        modifier = Modifier.weight(1f),
                        primary = false
                    ) { onDelete(account) }
                    PillButton(
                        text = "保存",
                        modifier = Modifier.weight(1f)
                    ) {
                        val label = labelState.text.toString().trim()
                        if (label.isBlank()) return@PillButton
                        onSave(
                            account.copy(
                                label = label,
                                token = if (cookieOnly) account.token
                                else tokenState.text.toString().trim(),
                                domain = domainState.text.toString().trim()
                                    .removePrefix("https://").removePrefix("http://").trimEnd('/')
                                    .ifBlank { "www.workbuddy.cn" },
                                locationId = locationState.text.toString().trim().toIntOrNull(),
                                enabled = enabled,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }
    }
}

/** 删除确认弹窗。 */
@Composable
fun DeleteDialog(
    account: Account,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    CardDialog(
        title = "删除账号？",
        summary = "将删除「${account.label.ifBlank { account.domain }}」及其凭证，此操作不可恢复。",
        onDismiss = onDismiss
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PillButton(text = "取消", modifier = Modifier.weight(1f), primary = false) { onDismiss() }
            PillButton(text = "删除", modifier = Modifier.weight(1f)) { onConfirm() }
        }
    }
}
