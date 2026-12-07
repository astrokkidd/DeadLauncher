package com.astrokkidd.deadlauncher.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
