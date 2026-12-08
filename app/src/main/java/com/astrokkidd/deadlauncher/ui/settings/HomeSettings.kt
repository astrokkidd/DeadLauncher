package com.astrokkidd.deadlauncher.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.astrokkidd.deadlauncher.music.Music
import com.astrokkidd.deadlauncher.ui.components.TChoice
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.data.HomeWidget
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TLabel
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal

/** Pick which panels appear on HOME, and in what order. */
@Composable
fun HomeScreenSection(settings: LauncherSettings) {
    val store = LauncherApp.instance.settings
    val t = LocalTerminal.current
    val active = settings.widgets
    val available = HomeWidget.entries.filter { it !in active }

    SettingsPanel("HOME SCREEN") {
        TLabel("ON HOME, TOP TO BOTTOM")
        if (active.isEmpty()) TText("> EMPTY. ONLY THE PROMPT IS SHOWN.", color = t.dim)
        active.forEachIndexed { i, w ->
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TText("%02d %s".format(i + 1, w.label), maxLines = 1, modifier = Modifier.weight(1f))
                TButton("^", size = 18.sp, enabled = i > 0) { store.moveWidget(w, -1) }
                TButton("v", size = 18.sp, enabled = i < active.lastIndex) { store.moveWidget(w, 1) }
                TButton("x", size = 18.sp) { store.removeWidget(w) }
            }
        }

        if (available.isNotEmpty()) {
            TLabel("ADD A WIDGET")
            available.forEach { w ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        TText(w.label, maxLines = 1)
                        TText(w.description, size = 15.sp, color = t.faint)
                    }
                    TButton("+", size = 18.sp) { store.addWidget(w) }
                }
            }
        }

        TButton("RESET LAYOUT") { store.update { it.copy(widgets = HomeWidget.DEFAULT) } }
    }
}

/** SYS > MUSIC: which app the MUSIC widget drives, and the optional access that shows the track. */
@Composable
fun MusicSection(settings: LauncherSettings) = SettingsPanel("MUSIC") {
    MusicControls(settings)
}

@Composable
private fun MusicControls(settings: LauncherSettings) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    var access by remember { mutableStateOf(Music.hasAccess(context)) }
    val apps = remember { Music.apps(context) }
    LifecycleResumeEffect(Unit) {
        access = Music.hasAccess(context)
        onPauseOrDispose { }
    }

    if (HomeWidget.MUSIC !in settings.widgets) {
        TText("> THE MUSIC WIDGET IS NOT ON HOME. ADD IT UNDER HOME SCREEN.", size = 16.sp, color = t.alert)
    }
    TLabel("CONTROLS")
    // null = whatever is playing, or played last.
    val options: List<String?> = listOf<String?>(null) + apps.map { it.pkg }
    TChoice(options, settings.musicApp, { pkg -> pkg?.let { p -> apps.first { it.pkg == p }.label.uppercase() } ?: "LAST PLAYED" }) { pkg ->
        app.settings.update { it.copy(musicApp = pkg) }
        // Like the clock and calendar, an app opened from HOME starts unlocked.
        if (pkg != null) app.security.setUnlocked(pkg, true)
    }
    TText(
        if (settings.musicApp == null) "> BUTTONS GO TO WHATEVER IS PLAYING, OR PLAYED LAST."
        else "> BUTTONS GO TO THIS APP. PLAY RESUMES IT EVEN WHEN IT'S CLOSED.",
        size = 16.sp,
        color = t.dim,
    )
    if (apps.isEmpty()) TText("> NO MUSIC APPS FOUND.", size = 16.sp, color = t.faint)

    TText(
        "> TRACK NAME + PROGRESS: ${if (access) "ON" else "OFF"}",
        color = if (access) t.dim else t.fg,
        modifier = Modifier.padding(top = 6.dp),
    )
    TText(
        "> NEEDS 'NOTIFICATION ACCESS', ANDROID'S ONLY WAY TO READ WHAT'S PLAYING. " +
            "DEAD LAUNCHER USES IT FOR THAT ALONE AND READS NO NOTIFICATIONS.",
        size = 16.sp,
        color = t.faint,
    )
    TButton(if (access) "MANAGE ACCESS" else "TURN ON ACCESS") { Music.openAccessSettings(context) }
}
