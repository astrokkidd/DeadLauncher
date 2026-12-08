package com.astrokkidd.deadlauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import com.astrokkidd.deadlauncher.ui.components.stableSystemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.toStyle
import com.astrokkidd.deadlauncher.ui.apps.AppsScreen
import com.astrokkidd.deadlauncher.ui.components.ScanlineOverlay
import com.astrokkidd.deadlauncher.ui.components.StatusBarVisibility
import com.astrokkidd.deadlauncher.ui.components.TRule
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.home.HomeScreen
import com.astrokkidd.deadlauncher.ui.settings.SettingsScreen
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.TerminalTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import com.astrokkidd.deadlauncher.ui.screensaver.ScreenSaverHost

private const val PAGE_COUNT = 3

/** Three swipeable screens: HOME | APPS | SYS. HOME's terminal also switches between them (ls, sys). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LauncherRoot(homeEvents: Flow<Unit>) {
    val settings by LauncherApp.instance.settings.state.collectAsStateWithLifecycle()
    StatusBarVisibility(settings.hideStatusBar)
    TerminalTheme(settings.toStyle()) {
        val t = LocalTerminal.current
        val pager = rememberPagerState(pageCount = { PAGE_COUNT })
        val scope = rememberCoroutineScope()
        val focusManager = LocalFocusManager.current

        // Home button pressed while we're already the foreground app.
        LaunchedEffect(homeEvents) {
            homeEvents.collect {
                focusManager.clearFocus()
                pager.animateScrollToPage(0)
            }
        }
        LaunchedEffect(pager.settledPage) { focusManager.clearFocus() }
        val imeVisible = rememberUpdatedState(WindowInsets.isImeVisible)
        // A launcher never exits on back; it just returns to HOME.
        BackHandler {
            if (pager.currentPage != 0) scope.launch { pager.animateScrollToPage(0) }
        }

        Box(Modifier.fillMaxSize().background(t.bg)) {
            ScreenSaverHost(settings, imeVisible = imeVisible.value) {
                Column(Modifier.fillMaxSize().stableSystemBarsPadding().imePadding()) {
                    HorizontalPager(state = pager, modifier = Modifier.weight(1f), userScrollEnabled = false) { page ->
                        when (page) {
                            0 -> HomeScreen(onNavigate = { page ->
                                scope.launch {
                                    // Let the keyboard finish closing first: the resize at the end of its
                                    // animation would otherwise pull the pager back to the prompt on HOME.
                                    withTimeoutOrNull(1500) { snapshotFlow { imeVisible.value }.first { !it } }
                                    delay(120)
                                    pager.animateScrollToPage(page)
                                }
                            })

                            1 -> AppsScreen(isActive = pager.settledPage == 1, onBack = { scope.launch { pager.animateScrollToPage(0) } })

                            else -> SettingsScreen(isActive = pager.settledPage == 2, onBack = { scope.launch { pager.animateScrollToPage(0) } })
                        }
                    }
                }
            }
            if (settings.scanlines) ScanlineOverlay()
        }
    }
}
