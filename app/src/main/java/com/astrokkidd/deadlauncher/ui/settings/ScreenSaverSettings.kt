package com.astrokkidd.deadlauncher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.data.SaverStyle
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TChoice
import com.astrokkidd.deadlauncher.ui.components.TLabel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.TToggle
import com.astrokkidd.deadlauncher.ui.screensaver.ScreenSaverControl
import com.astrokkidd.deadlauncher.ui.screensaver.screenTimeoutMs
import com.astrokkidd.deadlauncher.ui.screensaver.screensaverDelayMs
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal

private fun secs(ms: Long): String {
    if (ms >= 86_400_000L) return "NEVER" // "never" is stored as a huge number
    val s = ms / 1000
    return if (s >= 60 && s % 60 == 0L) "${s / 60}M" else "${s}S"
}

@Composable
fun ScreenSaverSection(settings: LauncherSettings) = SettingsPanel("SCREENSAVER") {
    val store = LauncherApp.instance.settings
    val context = LocalContext.current
    val t = LocalTerminal.current
    // The phone's screen timeout can change in Android settings while we're away.
    var timeout by remember { mutableLongStateOf(screenTimeoutMs(context)) }
    LifecycleResumeEffect(Unit) {
        timeout = screenTimeoutMs(context)
        onPauseOrDispose { }
    }

    TToggle("SCREENSAVER", settings.screensaver) { v -> store.update { it.copy(screensaver = v) } }
    if (settings.screensaver) {
        TLabel("STYLE")
        TChoice(SaverStyle.entries, settings.screensaverStyle, { it.label }) { v ->
            store.update { it.copy(screensaverStyle = v) }
        }
        TLabel("START AFTER")
        TChoice(listOf(0, 15, 30, 60, 120), settings.screensaverDelay, { if (it == 0) "HALF TIMEOUT" else secs(it * 1000L) }) { v ->
            store.update { it.copy(screensaverDelay = v) }
        }
        val start = screensaverDelayMs(context, settings)
        TText(
            "> SCREEN TURNS OFF: ${secs(timeout)} (ANDROID SETTING).\n> SAVER STARTS AFTER ${secs(start)} WITHOUT A TOUCH.",
            size = 16.sp,
            color = t.dim,
        )
        if (start >= timeout) {
            TText(
                "> THE SCREEN WILL TURN OFF FIRST: PICK A SHORTER DELAY OR RAISE THE SCREEN TIMEOUT.",
                size = 16.sp,
                color = t.alert,
            )
        }
        TText("> ONLY WHILE DEAD//OS IS ON SCREEN. ANY TAP WAKES IT.", size = 16.sp, color = t.faint)
    }
    TButton("PREVIEW") { ScreenSaverControl.preview() }
}
