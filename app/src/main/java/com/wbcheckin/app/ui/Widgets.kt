package com.wbcheckin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/** HyperOS 风格配色（随系统深浅色切换）。 */
object WBColors {
    val accentLight = Color(0xFF0088FF)
    val accentDark = Color(0xFF0091FF)

    val bgLight = Color(0xFFF3F4F6)
    val bgDark = Color(0xFF0C0C0E)
    val cardLight = Color(0xFFFFFFFF)
    val cardDark = Color(0xFF1B1B1D)

    val textPrimaryLight = Color(0xDE000000)
    val textPrimaryDark = Color(0xDEFFFFFF)
    val textSecondaryLight = Color(0x99000000)
    val textSecondaryDark = Color(0x99FFFFFF)

    val successLight = Color(0xFF28C05A)
    val successDark = Color(0xFF30D158)
    val warnLight = Color(0xFFFF9500)
    val warnDark = Color(0xFFFF9F0A)
    val errorLight = Color(0xFFFF453A)
    val errorDark = Color(0xFFFF6961)

    @Composable
    fun bg(): Color = if (isSystemInDarkTheme()) bgDark else bgLight

    @Composable
    fun card(): Color = if (isSystemInDarkTheme()) cardDark else cardLight

    @Composable
    fun accent(): Color = if (isSystemInDarkTheme()) accentDark else accentLight

    @Composable
    fun textPrimary(): Color = if (isSystemInDarkTheme()) textPrimaryDark else textPrimaryLight

    @Composable
    fun textSecondary(): Color = if (isSystemInDarkTheme()) textSecondaryDark else textSecondaryLight

    @Composable
    fun success(): Color = if (isSystemInDarkTheme()) successDark else successLight

    @Composable
    fun warn(): Color = if (isSystemInDarkTheme()) warnDark else warnLight

    @Composable
    fun error(): Color = if (isSystemInDarkTheme()) errorDark else errorLight
}

@Composable
fun H1(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = WBColors.textPrimary(),
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
fun H2(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = WBColors.textPrimary(),
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
fun BodyText(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    Text(
        text = text,
        modifier = modifier,
        color = color ?: WBColors.textPrimary(),
        fontSize = 15.sp
    )
}

@Composable
fun Text13(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    Text(
        text = text,
        modifier = modifier,
        color = color ?: WBColors.textSecondary(),
        fontSize = 13.sp
    )
}

/** 分组小标题（灰色小字）。 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp),
        color = WBColors.textSecondary(),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold
    )
}

/** HyperOS 风格圆角卡片（miuix Card）。 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        pressFeedbackType = if (onClick != null) PressFeedbackType.Sink else PressFeedbackType.None,
        showIndication = true,
        onClick = onClick,
        onLongPress = onLongPress
    ) {
        Box(Modifier.padding(16.dp)) { content() }
    }
}

/** 简单的行内 chip（状态标签）。 */
@Composable
fun Chip(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** 通用页面头：返回箭头 + 标题。 */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(WBColors.card())
                .clickable { onBack() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "‹",
                color = WBColors.textPrimary(),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = title,
            modifier = Modifier.padding(start = 12.dp),
            color = WBColors.textPrimary(),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** 主按钮（miuix Button，胶囊）。 */
@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = 999.dp,
        colors = if (primary) ButtonDefaults.buttonColorsPrimary()
        else ButtonDefaults.buttonColors()
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** miuix 开关。 */
@Composable
fun WBSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier
    )
}

/** 两列统计格子。 */
@Composable
fun StatCell(
    title: String,
    value: String,
    unit: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Text(text = title, color = WBColors.textSecondary(), fontSize = 12.sp)
        Row(
            Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                color = valueColor,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = unit,
                modifier = Modifier.padding(bottom = 4.dp),
                color = WBColors.textSecondary(),
                fontSize = 12.sp
            )
        }
    }
}
