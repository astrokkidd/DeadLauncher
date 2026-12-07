package com.astrokkidd.deadlauncher

import androidx.compose.ui.graphics.Color
import android.app.Application
import com.astrokkidd.deadlauncher.data.AppRepository
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.data.SettingsStore
import com.astrokkidd.deadlauncher.data.WeatherRepository
import com.astrokkidd.deadlauncher.security.SecurityStore
import com.astrokkidd.deadlauncher.ui.theme.TerminalStyle
import com.astrokkidd.deadlauncher.ui.theme.terminalStyle

/**
 * Holds the app-wide singletons. The launcher, the lock screen and the strict-mode
 * accessibility service all run in this one process and share these stores.
 */
class LauncherApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var security: SecurityStore
        private set
    lateinit var apps: AppRepository
        private set
    lateinit var weather: WeatherRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsStore(this)
        security = SecurityStore(this)
        apps = AppRepository(this)
        weather = WeatherRepository(this)
    }

    companion object {
        lateinit var instance: LauncherApp
            private set
    }
}

fun LauncherSettings.toStyle(): TerminalStyle = terminalStyle(
    fg = Color(fg),
    secondary = secondary?.let { Color(it) },
    background = background?.let { Color(it) },
    glow = glow,
    scale = textScale.factor,
)
