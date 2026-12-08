package com.astrokkidd.deadlauncher.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.music.Music
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal

private fun mmss(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/** Transport controls for the linked music app, or for whatever was playing last. */
@Composable
fun MusicPanel(settings: LauncherSettings) {
    val context = LocalContext.current
    val t = LocalTerminal.current
    val linked = settings.musicApp
    var pokes by remember { mutableIntStateOf(0) }
    val now = rememberTicker(1000)
    val np = remember(now, pokes, linked) { Music.nowPlaying(context, linked) }
    val appName = remember(np.pkg) { np.pkg?.let { Music.label(context, it).uppercase() } }

    fun press(action: Music.Action) {
        Music.send(context, linked, action)
        pokes++
    }

    TPanel(
        "MUSIC" + (appName?.let { " :: ${it.take(16)}" } ?: ""),
        Modifier.clickable { Music.openApp(context, np.pkg ?: linked) },
    ) {
        when {
            np.title != null -> {
                TText(np.title, size = 24.sp, maxLines = 1)
                np.artist?.let { TText(it, color = t.dim, maxLines = 1) }
                if (np.durationMs > 0) {
                    val pos = np.positionMs.coerceAtMost(np.durationMs)
                    TText(
                        "${bar(pos.toFloat() / np.durationMs, 14)} ${mmss(pos)}/${mmss(np.durationMs)}",
                        size = 16.sp,
                        color = t.dim,
                        maxLines = 1,
                    )
                }
            }
            np.known -> TText(
                if (linked != null) "> NOT PLAYING. PRESS PLAY TO RESUME." else "> NOTHING PLAYING.",
                color = t.dim,
            )
            else -> {
                TText(if (np.playing) "> SOMETHING IS PLAYING." else "> PAUSED / IDLE.", color = t.dim)
                TText(
                    "> TRACK NAMES NEED NOTIFICATION ACCESS: SYS > HOME SCREEN.",
                    size = 16.sp,
                    color = t.faint,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            // PREVIOUS: most players restart the track first, then go back a track on a second press.
            TButton("|<<", size = 26.sp) { press(Music.Action.PREVIOUS) }
            TButton(if (np.playing) "||" else " > ", size = 26.sp) { press(Music.Action.TOGGLE) }
            TButton(">>|", size = 26.sp) { press(Music.Action.NEXT) }
        }
    }
}
