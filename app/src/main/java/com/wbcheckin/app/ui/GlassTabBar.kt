package com.wbcheckin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem

/** 底栏图标：HyperOS 风格线性矢量（24dp 视口，1.5dp 描边） */
object WbIcons {

    val Home: ImageVector = strokeIcon("WbHome") {
        // 屋顶
        moveTo(3.4f, 10.6f)
        lineTo(12f, 3.2f)
        lineTo(20.6f, 10.6f)
        // 屋身
        moveTo(5.4f, 9.6f)
        lineTo(5.4f, 20.2f)
        lineTo(18.6f, 20.2f)
        lineTo(18.6f, 9.6f)
    }

    val Account: ImageVector = strokeIcon("WbAccount") {
        // 头
        moveTo(12f, 3.6f)
        curveTo(14.55f, 3.6f, 16.6f, 5.65f, 16.6f, 8.2f)
        curveTo(16.6f, 10.75f, 14.55f, 12.8f, 12f, 12.8f)
        curveTo(9.45f, 12.8f, 7.4f, 10.75f, 7.4f, 8.2f)
        curveTo(7.4f, 5.65f, 9.45f, 3.6f, 12f, 3.6f)
        // 肩
        moveTo(4.2f, 20.8f)
        curveTo(4.7f, 17.0f, 7.9f, 15.0f, 12f, 15.0f)
        curveTo(16.1f, 15.0f, 19.3f, 17.0f, 19.8f, 20.8f)
    }

    private fun strokeIcon(name: String, pathBuilder: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = pathBuilder
            )
        }.build()
}

data class TabSpec(val icon: ImageVector, val title: String)

/**
 * HyperOS 4 液态玻璃悬浮导航栏（Miuix `GlassNavigationBar`）：
 * 整条胶囊浮在内容之上，材质、描边、投影、指示器全部走 Miuix 的
 * GlassMaterial / GlassEdgeStrokes，浅色深色随系统自动切换。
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
    GlassNavigationBar(
        items = tabs.map { GlassNavigationItem(it.icon, label = it.title) },
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        backdrop = backdrop,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        selectedColor = if (isLight) Color(0xFF1A1A1A) else Color(0xFFF2F2F2),
        unselectedColor = if (isLight) Color(0xFF8E8E93) else Color(0xFF9C9CA2)
    )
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
        val backdrop = rememberLayerBackdrop()

        Box(
            Modifier
                .matchParentSize()
                .layerBackdrop(backdrop)
                .background(WBColors.bg())
        ) {
            content(Modifier.fillMaxSize())
        }

        GlassTabBar(
            backdrop = backdrop,
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = Modifier.align(Alignment.BottomCenter).width(200.dp)
        )
    }
}
