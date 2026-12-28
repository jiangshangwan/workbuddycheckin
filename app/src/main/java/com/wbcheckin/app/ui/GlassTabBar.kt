package com.wbcheckin.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule

data class TabSpec(val icon: String, val title: String)

/**
 * 液态玻璃底栏（Kyant0 Backdrop）：
 * 每个标签是一块胶囊玻璃，选中态用 BlendMode.Hue 上色调，
 * 未选中用半透明表面保证可读性（官方 Glass Bottom Bar 教程配方）。
 */
@Composable
fun GlassTabBar(
    backdrop: Backdrop,
    tabs: List<TabSpec>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = !isSystemInDarkTheme()
    val containerColor = if (isLight) Color(0xFFFAFAFA).copy(alpha = 0.45f)
    else Color(0xFF121212).copy(alpha = 0.45f)
    val accent = if (isLight) Color(0xFF0088FF) else Color(0xFF0091FF)

    Row(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(62.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(Capsule())
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            vibrancy()
                            blur(4f.dp.toPx())
                            lens(16f.dp.toPx(), 32f.dp.toPx())
                        },
                        onDrawSurface = {
                            if (selected) {
                                drawRect(accent, blendMode = BlendMode.Hue)
                                drawRect(
                                    if (isLight) Color.White.copy(alpha = 0.55f)
                                    else Color.White.copy(alpha = 0.16f)
                                )
                            } else {
                                drawRect(containerColor)
                            }
                        }
                    )
                    .clickable { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    text = tab.icon,
                    style = TextStyle(fontSize = 18.sp)
                )
                BasicText(
                    text = tab.title,
                    modifier = Modifier.padding(top = 2.dp),
                    style = TextStyle(
                        color = if (selected) WBColors.textPrimary()
                        else WBColors.textSecondary(),
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                )
            }
        }
    }
}

/**
 * 应用根布局：内容层铺满整屏并导出为 backdrop，
 * 底栏悬浮在内容之上取背景做液态玻璃。
 */
@Composable
fun GlassScaffold(
    tabs: List<TabSpec>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    content: @Composable (Modifier) -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        val backgroundColor = WBColors.bg()
        val backdrop = rememberLayerBackdrop {
            drawRect(backgroundColor)
            drawContent()
        }

        content(Modifier.layerBackdrop(backdrop))

        GlassTabBar(
            backdrop = backdrop,
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        )
    }
}
