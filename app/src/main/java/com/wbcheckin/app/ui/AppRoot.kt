package com.wbcheckin.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.wbcheckin.app.data.Account
import com.wbcheckin.app.data.AccountStore
import com.wbcheckin.app.net.CheckInRunner
import com.wbcheckin.app.prefs.Settings
import com.wbcheckin.app.work.Scheduler
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private sealed interface Overlay {
    data object Login : Overlay
    data object Logs : Overlay
}

/**
 * 应用根：Miuix 主题 + 液态玻璃底栏（主页 / 我的）。
 */
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var refreshTick by remember { mutableIntStateOf(0) }
    val accounts = remember(refreshTick) { AccountStore(context).loadAll() }
    val dashboard = remember(refreshTick) { Stats.build(context) }
    val settings = remember(refreshTick) { Settings(context) }

    var running by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    var editing by remember { mutableStateOf<Account?>(null) }
    var deleting by remember { mutableStateOf<Account?>(null) }

    fun run(travel: Boolean, travelOnly: Boolean, checkOnly: Boolean = false) {
        if (running || refreshing) return
        if (checkOnly) refreshing = true else running = true
        scope.launch {
            val summary = CheckInRunner.run(
                context = context,
                travel = travel,
                travelOnly = travelOnly,
                checkOnly = checkOnly,
                notify = !checkOnly
            )
            running = false
            refreshing = false
            refreshTick++
            Toast.makeText(
                context,
                if (checkOnly) "数据已刷新：$summary" else "运行完成：$summary",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
        when (val o = overlay) {
            Overlay.Login -> LoginScreen(
                scope = scope,
                onDone = {
                    overlay = null
                    refreshTick++
                },
                onBack = { overlay = null }
            )

            Overlay.Logs -> LogScreen(
                onBack = { overlay = null },
                onCleared = { refreshTick++ }
            )

            null -> GlassScaffold(
                tabs = listOf(TabSpec(WbIcons.Home, "主页"), TabSpec(WbIcons.Account, "我的")),
                selectedIndex = tab,
                onSelect = { tab = it }
            ) { contentModifier ->
                Box(contentModifier.fillMaxSize()) {
                    when (tab) {
                        0 -> HomeScreen(
                            dashboard = dashboard,
                            running = running,
                            refreshing = refreshing,
                            onRun = { travel, travelOnly -> run(travel, travelOnly) },
                            onRefresh = { run(travel = true, travelOnly = false, checkOnly = true) },
                            onOpenLogs = { overlay = Overlay.Logs }
                        )

                        else -> MeScreen(
                            accounts = accounts,
                            autoEnabled = settings.autoEnabled,
                            hour = settings.hour,
                            minute = settings.minute,
                            travelEnabled = settings.travelEnabled,
                            notifyEnabled = settings.notifyEnabled,
                            onToggleAccount = { acc, enabled ->
                                AccountStore(context).upsert(acc.copy(enabled = enabled))
                                refreshTick++
                            },
                            onEditAccount = { editing = it },
                            onDeleteAccount = { deleting = it },
                            onOpenLogin = { overlay = Overlay.Login },
                            onOpenLogs = { overlay = Overlay.Logs },
                            onToggleAuto = { on ->
                                settings.autoEnabled = on
                                Scheduler.schedule(context)
                                refreshTick++
                            },
                            onSetTime = { h, m ->
                                settings.hour = h
                                settings.minute = m
                                Scheduler.schedule(context)
                                refreshTick++
                            },
                            onToggleTravel = { on ->
                                settings.travelEnabled = on
                                if (!on) Scheduler.cancelTravelChain(context)
                                refreshTick++
                            },
                            onToggleNotify = { on ->
                                settings.notifyEnabled = on
                                refreshTick++
                            }
                        )
                    }
                }
            }
        }

        editing?.let { acc ->
            AccountDialog(
                account = acc,
                onSave = { updated ->
                    AccountStore(context).upsert(updated)
                    editing = null
                    refreshTick++
                },
                onDelete = {
                    editing = null
                    deleting = acc
                },
                onDismiss = { editing = null }
            )
        }

        deleting?.let { acc ->
            DeleteDialog(
                account = acc,
                onConfirm = {
                    AccountStore(context).delete(acc.id)
                    deleting = null
                    refreshTick++
                },
                onDismiss = { deleting = null }
            )
        }
    }
}
