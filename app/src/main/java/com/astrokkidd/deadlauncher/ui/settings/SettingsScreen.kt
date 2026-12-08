package com.astrokkidd.deadlauncher.ui.settings

import android.Manifest
import android.app.WallpaperManager
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.HomeRole
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.rememberHomeRole
import com.astrokkidd.deadlauncher.data.CalendarRepository
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.data.DEFAULT_BACKGROUND
import com.astrokkidd.deadlauncher.data.LocationHelper
import com.astrokkidd.deadlauncher.data.Place
import com.astrokkidd.deadlauncher.ui.components.BackArrow
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TChoice
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TLabel
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.TToggle
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.BgColor
import com.astrokkidd.deadlauncher.ui.theme.TermColor
import com.astrokkidd.deadlauncher.toStyle
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.astrokkidd.deadlauncher.ui.theme.TextScale
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(isActive: Boolean, onBack: () -> Unit) {
    val settings by LauncherApp.instance.settings.state.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackArrow(onBack)
            TText("~/sys $ ./configure", size = 16.sp, color = LocalTerminal.current.dim)
        }
        DisplaySection(settings)
        ScreenSaverSection(settings)
        HomeScreenSection(settings)
        MusicSection(settings)
        WeatherSection(settings)
        CalendarSection(settings)
        LauncherSection()
        SecuritySection(isActive)
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Paints the system lock screen wallpaper a solid colour, with the launcher's CRT scanlines and
 * vignette over it when [scanlines] is on. Drawn at full screen size so the lines stay crisp.
 */
private suspend fun setLockScreenColor(context: Context, argb: Int, scanlines: Boolean): Boolean = withContext(Dispatchers.IO) {
    val metrics = context.resources.displayMetrics
    val (w, h) = if (scanlines) {
        val bounds = context.getSystemService(android.view.WindowManager::class.java)
            ?.let { if (android.os.Build.VERSION.SDK_INT >= 30) it.maximumWindowMetrics.bounds else null }
        (bounds?.width() ?: metrics.widthPixels) to (bounds?.height() ?: metrics.heightPixels)
    } else 64 to 64
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }
    if (scanlines) {
        // Same pattern as ScanlineOverlay: a dark line every 3dp, then a vignette.
        val canvas = android.graphics.Canvas(bitmap)
        val density = metrics.density
        val line = android.graphics.Paint().apply {
            color = android.graphics.Color.argb((0.28f * 255).toInt(), 0, 0, 0)
            strokeWidth = maxOf(1f, density * 0.8f)
        }
        var y = 0f
        while (y < h) {
            canvas.drawLine(0f, y, w.toFloat(), y, line)
            y += 3 * density
        }
        val vignette = android.graphics.Paint().apply {
            shader = android.graphics.RadialGradient(
                w / 2f, h / 2f, maxOf(w, h) * 0.75f,
                intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, android.graphics.Color.argb((0.55f * 255).toInt(), 0, 0, 0)),
                floatArrayOf(0f, 0.55f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignette)
    }
    runCatching {
        WallpaperManager.getInstance(context).setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)
    }.isSuccess
}

@Composable
private fun ColorSection(settings: LauncherSettings) {
    val store = LauncherApp.instance.settings
    val t = LocalTerminal.current
    val textPresets = TermColor.entries.map { it.label to it.argb }
    // Effective (opaque) colours, used as each editor's starting point.
    val shownSecondary = lerp(t.bg, t.dim.copy(alpha = 1f), t.dim.alpha)

    ColorSetting(
        title = "PRIMARY",
        value = settings.fg,
        effective = t.fg,
        presets = textPresets,
        preview = { c -> settings.copy(fg = c.toArgb().toLong() and 0xFFFFFFFFL).toStyle() },
    ) { v -> store.update { it.copy(fg = v ?: TermColor.GREEN.argb) } }

    ColorSetting(
        title = "SECONDARY",
        value = settings.secondary,
        effective = shownSecondary,
        presets = textPresets,
        autoLabel = "AUTO",
        preview = { c -> settings.copy(secondary = c.toArgb().toLong() and 0xFFFFFFFFL).toStyle() },
    ) { v -> store.update { it.copy(secondary = v) } }

    ColorSetting(
        title = "BACKGROUND",
        value = settings.background,
        effective = t.bg,
        presets = BgColor.entries.map { it.label to it.argb },
        autoLabel = "AUTO",
        preview = { c -> settings.copy(background = c.toArgb().toLong() and 0xFFFFFFFFL).toStyle() },
    ) { v -> store.update { it.copy(background = v) } }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var wallpaperStatus by remember { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(6.dp))
    TButton("SET PHONE LOCK SCREEN TO BACKGROUND") {
        val color = t.bg.copy(alpha = 1f).toArgb()
        wallpaperStatus = "> WRITING WALLPAPER..."
        scope.launch {
            wallpaperStatus = if (setLockScreenColor(context, color, settings.scanlines)) "> LOCK SCREEN SET TO ${hexOf(color.toLong())}" + (if (settings.scanlines) " + SCANLINES." else ".")
            else "> FAILED: THIS PHONE REFUSED THE LOCK SCREEN WALLPAPER."
        }
    }
    wallpaperStatus?.let { TText(it, size = 16.sp, color = t.dim) }

    if (settings.fg != TermColor.GREEN.argb || settings.secondary != null || settings.background != DEFAULT_BACKGROUND) {
        TButton("RESET COLOURS") {
            store.update { it.copy(fg = TermColor.GREEN.argb, secondary = null, background = DEFAULT_BACKGROUND) }
        }
    }
}

@Composable
private fun DisplaySection(settings: LauncherSettings) {
    val store = LauncherApp.instance.settings
    var username by remember { mutableStateOf(settings.username) }
    SettingsPanel("DISPLAY") {
        ColorSection(settings)
        TLabel("TEXT SIZE")
        TChoice(TextScale.entries, settings.textScale, { it.label }) { s -> store.update { it.copy(textScale = s) } }
        Spacer(Modifier.height(6.dp))
        TToggle("CRT SCANLINES", settings.scanlines) { v -> store.update { it.copy(scanlines = v) } }
        TToggle("TEXT GLOW", settings.glow) { v -> store.update { it.copy(glow = v) } }
        TToggle("HIDE NOTIFICATION BAR", settings.hideStatusBar) { v -> store.update { it.copy(hideStatusBar = v) } }
        TToggle("24-HOUR CLOCK", settings.use24h) { v -> store.update { it.copy(use24h = v) } }
        TToggle("SHOW SECONDS", settings.showSeconds) { v -> store.update { it.copy(showSeconds = v) } }
        TLabel("USERNAME (PROMPT)")
        TInput(
            value = username,
            onValueChange = { v ->
                username = v.filterNot { it.isWhitespace() }
                store.update { it.copy(username = username.ifEmpty { "user" }) }
            },
            placeholder = "user",
            maxLength = 16,
        )
    }
}

@Composable
private fun WeatherSection(settings: LauncherSettings) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var status by remember { mutableStateOf<String?>(null) }

    fun setLocation(name: String, lat: Double, lon: Double) {
        app.settings.update { it.copy(locationName = name, latitude = lat, longitude = lon) }
        scope.launch { app.weather.refresh(lat, lon, force = true) }
    }

    fun search() {
        if (query.isBlank()) return
        status = "> SEARCHING..."
        scope.launch {
            try {
                results = app.weather.search(query)
                status = if (results.isEmpty()) "> NO MATCHES." else null
            } catch (e: Exception) {
                results = emptyList()
                status = "> LINK FAILURE. CHECK CONNECTION."
            }
        }
    }

    fun locate() {
        status = "> ACQUIRING GPS FIX..."
        scope.launch {
            val loc = LocationHelper.currentLocation(context)
            if (loc == null) {
                status = "> NO FIX AVAILABLE. IS LOCATION ON?"
            } else {
                val name = LocationHelper.placeName(context, loc)
                    ?: "GPS %.2f,%.2f".format(loc.latitude, loc.longitude)
                setLocation(name, loc.latitude, loc.longitude)
                status = "> LOCKED ON: ${name.uppercase()}"
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locate() else status = "> LOCATION PERMISSION DENIED."
    }

    SettingsPanel("WEATHER") {
        TLabel("UNITS")
        TChoice(listOf(false, true), settings.fahrenheit, { if (it) "°F / MPH" else "°C / KM/H" }) { f ->
            app.settings.update { it.copy(fahrenheit = f) }
        }
        TLabel("LOCATION")
        TText(settings.locationName?.uppercase() ?: "UNSET", color = if (settings.locationName == null) t.dim else t.fg)
        Spacer(Modifier.height(6.dp))
        TInput(
            value = query,
            onValueChange = { query = it },
            placeholder = "CITY NAME",
            imeAction = ImeAction.Search,
            onAction = ::search,
        )
        Row {
            TButton("SEARCH", onClick = ::search)
            TButton("USE GPS") {
                val granted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) locate() else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        results.forEach { p ->
            TText(
                "> ${p.display}",
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        setLocation(p.display, p.lat, p.lon)
                        results = emptyList()
                        query = ""
                        status = "> LOCKED ON: ${p.name.uppercase()}"
                    }
                    .padding(vertical = 6.dp),
            )
        }
        status?.let { TText(it, color = t.dim) }
    }
}

@Composable
private fun LauncherSection() {
    val context = LocalContext.current
    val t = LocalTerminal.current
    val home = rememberHomeRole()
    val isDefault = home.isDefault
    SettingsPanel("LAUNCHER") {
        TText("> DEFAULT HOME APP: ${if (isDefault) "YES" else "NO"}", color = if (isDefault) t.dim else t.alert)
        // Only offered while another launcher is the default: no shortcut to switching away.
        if (!isDefault) TButton("SET AS DEFAULT HOME") { home.request() }
        TButton("RESCAN APPS") { LauncherApp.instance.apps.refresh() }
    }
}
