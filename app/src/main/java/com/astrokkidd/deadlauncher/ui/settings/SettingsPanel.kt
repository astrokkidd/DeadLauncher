package com.astrokkidd.deadlauncher.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal

/**
 * A SYS panel that folds shut when its title is tapped. The folded state is remembered
 * between visits, keyed by [id] (so a panel whose title changes, like SECURITY, keeps it).
 */
@Composable
fun SettingsPanel(title: String, id: String = title, content: @Composable ColumnScope.() -> Unit) {
    val store = LauncherApp.instance.settings
    val settings by store.state.collectAsStateWithLifecycle()
    val t = LocalTerminal.current
    val collapsed = id in settings.collapsedPanels

    TPanel(
        title = if (collapsed) "+ $title" else "- $title",
        onTitleClick = { store.togglePanel(id) },
    ) {
        if (collapsed) {
            TText(
                "> FOLDED. TAP TO OPEN.",
                size = 16.sp,
                color = t.faint,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { store.togglePanel(id) }
                    .padding(vertical = 2.dp),
            )
        } else {
            content()
        }
    }
}
