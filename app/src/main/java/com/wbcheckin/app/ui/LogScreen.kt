package com.wbcheckin.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wbcheckin.app.data.LogStore

/** 运行日志页。 */
@Composable
fun LogScreen(onBack: () -> Unit, onCleared: () -> Unit) {
    val context = LocalContext.current
    val entries = remember { mutableStateOf(LogStore(context).loadAll()) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "运行日志", onBack = onBack)

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text13("最近 ${entries.value.size} 条记录")
            Spacer(Modifier.weight(1f))
            PillButton(
                text = "清空日志",
                primary = false
            ) {
                LogStore(context).clear()
                entries.value = emptyList()
                onCleared()
            }
        }

        if (entries.value.isEmpty()) {
            Text13(
                text = "暂无日志",
                modifier = Modifier.padding(24.dp)
            )
        } else {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 24.dp)
            ) {
                items(entries.value) { entry ->
                    AppCard(Modifier.padding(bottom = 8.dp)) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BodyText(entry.title)
                                Spacer(Modifier.weight(1f))
                                Text13(Stats.logTime(entry.time))
                            }
                            if (entry.detail.isNotBlank()) {
                                Text13(
                                    text = entry.detail,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
