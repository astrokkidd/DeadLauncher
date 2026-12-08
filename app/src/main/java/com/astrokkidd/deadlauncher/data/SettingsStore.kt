package com.astrokkidd.deadlauncher.data

import android.content.Context
import androidx.core.content.edit
import com.astrokkidd.deadlauncher.ui.theme.BgColor
import com.astrokkidd.deadlauncher.ui.theme.TermColor
import com.astrokkidd.deadlauncher.ui.theme.TextScale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections

/** Default theme: PHOSPHOR text, AUTO secondary, VOID background. */
val DEFAULT_BACKGROUND: Long = BgColor.VOID.argb

data class LauncherSettings(
    /** ARGB text colour. */
    val fg: Long = TermColor.GREEN.argb,
    /** ARGB secondary colour, or null to derive it from [fg]. */
    val secondary: Long? = null,
    /** ARGB background colour, or null for AUTO (a dark shade of [fg]). */
    val background: Long? = DEFAULT_BACKGROUND,
    val scanlines: Boolean = true,
    val glow: Boolean = false,
    /** Hide the status (notification) bar on the launcher's screens; swipe down to peek. */
    val hideStatusBar: Boolean = false,
    val textScale: TextScale = TextScale.MEDIUM,
    val use24h: Boolean = true,
    val showSeconds: Boolean = true,
    val fahrenheit: Boolean = false,
    val locationName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val showEvents: Boolean = true,
    /** HOME calendar shows only the upcoming events, without the month grid. */
    val calendarCompact: Boolean = false,
    /** Event tags in each calendar's own colour (false: in the text colour). */
    val calendarColorTags: Boolean = true,
    /** Calendar ids left off the home screen (new calendars show up by default). */
    val hiddenCalendars: Set<Long> = emptySet(),
    val username: String = "user",
    /** Package names, in display order. */
    /** Panels on the HOME page, top to bottom. */
    val widgets: List<HomeWidget> = HomeWidget.DEFAULT,
    /** SYS panels the user has folded shut, by id. */
    val collapsedPanels: Set<String> = emptySet(),
    /** Package the MUSIC widget controls, or null for whatever is (or was last) playing. */
    val musicApp: String? = null,
    /** Bouncing DEAD//OS logo after a stretch of no touches, while the launcher is on screen. */
    val screensaver: Boolean = true,
    /** Seconds of inactivity before it starts; 0 = half the phone's screen timeout. */
    val screensaverDelay: Int = 0,
    val screensaverStyle: SaverStyle = SaverStyle.LOGO,
    val favorites: List<String> = emptyList(),
)

/** Non-sensitive launcher preferences (theme, weather, favorites). */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<LauncherSettings> = _state.asStateFlow()

    fun update(block: (LauncherSettings) -> LauncherSettings) {
        val next = block(_state.value)
        if (next == _state.value) return
        _state.value = next
        save(next)
    }

    fun toggleFavorite(pkg: String) = update { s ->
        s.copy(favorites = if (pkg in s.favorites) s.favorites - pkg else s.favorites + pkg)
    }

    fun moveFavorite(pkg: String, delta: Int) = update { s ->
        val list = s.favorites.toMutableList()
        val from = list.indexOf(pkg)
        val to = from + delta
        if (from < 0 || to !in list.indices) s
        else {
            Collections.swap(list, from, to)
            s.copy(favorites = list)
        }
    }

    fun togglePanel(id: String) = update { s ->
        s.copy(collapsedPanels = if (id in s.collapsedPanels) s.collapsedPanels - id else s.collapsedPanels + id)
    }

    fun addWidget(w: HomeWidget) = update { s -> if (w in s.widgets) s else s.copy(widgets = s.widgets + w) }

    fun removeWidget(w: HomeWidget) = update { s -> s.copy(widgets = s.widgets - w) }

    fun moveWidget(w: HomeWidget, delta: Int) = update { s ->
        val list = s.widgets.toMutableList()
        val from = list.indexOf(w)
        val to = from + delta
        if (from < 0 || to !in list.indices) s
        else {
            Collections.swap(list, from, to)
            s.copy(widgets = list)
        }
    }

    private fun load(): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            fg = if (prefs.contains(K_FG)) prefs.getLong(K_FG, d.fg)
            else enumOr(prefs.getString(K_COLOR, null), TermColor.GREEN).argb, // pre-custom-colour installs
            secondary = if (prefs.contains(K_SECONDARY)) prefs.getLong(K_SECONDARY, 0) else null,
            // Never chosen: VOID. A stored 0 means the user picked AUTO.
            background = if (prefs.contains(K_BACKGROUND)) prefs.getLong(K_BACKGROUND, 0).takeIf { it != BG_AUTO } else d.background,
            scanlines = prefs.getBoolean(K_SCANLINES, d.scanlines),
            glow = prefs.getBoolean(K_GLOW, d.glow),
            hideStatusBar = prefs.getBoolean(K_HIDE_STATUS, d.hideStatusBar),
            textScale = enumOr(prefs.getString(K_SCALE, null), d.textScale),
            use24h = prefs.getBoolean(K_24H, d.use24h),
            showSeconds = prefs.getBoolean(K_SECONDS, d.showSeconds),
            fahrenheit = prefs.getBoolean(K_FAHRENHEIT, d.fahrenheit),
            locationName = prefs.getString(K_LOC_NAME, null),
            latitude = prefs.getString(K_LAT, null)?.toDoubleOrNull(),
            longitude = prefs.getString(K_LON, null)?.toDoubleOrNull(),
            showEvents = prefs.getBoolean(K_EVENTS, d.showEvents),
            calendarCompact = prefs.getBoolean(K_CAL_COMPACT, d.calendarCompact),
            calendarColorTags = prefs.getBoolean(K_CAL_COLORS, d.calendarColorTags),
            hiddenCalendars = prefs.getString(K_HIDDEN_CALS, null)
                ?.split(',')?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet(),
            username = prefs.getString(K_USER, null) ?: d.username,
            favorites = prefs.getString(K_FAVORITES, null)
                ?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
            widgets = HomeWidget.parse(prefs.getString(K_WIDGETS, null)),
            collapsedPanels = prefs.getStringSet(K_COLLAPSED, null)?.toSet() ?: emptySet(),
            musicApp = prefs.getString(K_MUSIC_APP, null),
            screensaver = prefs.getBoolean(K_SAVER, d.screensaver),
            screensaverDelay = prefs.getInt(K_SAVER_DELAY, d.screensaverDelay),
            screensaverStyle = enumOr(prefs.getString(K_SAVER_STYLE, null), d.screensaverStyle),
        )
    }

    private fun save(s: LauncherSettings) = prefs.edit {
        remove(K_COLOR)
        putLong(K_FG, s.fg)
        s.secondary?.let { putLong(K_SECONDARY, it) } ?: remove(K_SECONDARY)
        putLong(K_BACKGROUND, s.background ?: BG_AUTO)
        putBoolean(K_SCANLINES, s.scanlines)
        putBoolean(K_GLOW, s.glow)
        putBoolean(K_HIDE_STATUS, s.hideStatusBar)
        putString(K_SCALE, s.textScale.name)
        putBoolean(K_24H, s.use24h)
        putBoolean(K_SECONDS, s.showSeconds)
        putBoolean(K_FAHRENHEIT, s.fahrenheit)
        putString(K_LOC_NAME, s.locationName)
        putString(K_LAT, s.latitude?.toString())
        putString(K_LON, s.longitude?.toString())
        putBoolean(K_EVENTS, s.showEvents)
        putBoolean(K_CAL_COMPACT, s.calendarCompact)
        putBoolean(K_CAL_COLORS, s.calendarColorTags)
        putString(K_HIDDEN_CALS, s.hiddenCalendars.joinToString(","))
        putString(K_USER, s.username)
        putString(K_FAVORITES, s.favorites.joinToString("\n"))
        putString(K_WIDGETS, s.widgets.joinToString(",") { it.name })
        putStringSet(K_COLLAPSED, s.collapsedPanels)
        putString(K_MUSIC_APP, s.musicApp)
        putBoolean(K_SAVER, s.screensaver)
        putInt(K_SAVER_DELAY, s.screensaverDelay)
        putString(K_SAVER_STYLE, s.screensaverStyle.name)
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default

    private companion object {
        const val K_COLOR = "color"
        const val K_FG = "fg_argb"
        const val K_SECONDARY = "secondary_argb"
        const val K_BACKGROUND = "background_argb"
        /** Stored in place of a colour when the background is AUTO (0 is fully transparent, never a real pick). */
        const val BG_AUTO = 0L
        const val K_SCANLINES = "scanlines"
        const val K_GLOW = "glow"
        const val K_HIDE_STATUS = "hide_status_bar"
        const val K_SCALE = "text_scale"
        const val K_24H = "use_24h"
        const val K_SECONDS = "show_seconds"
        const val K_FAHRENHEIT = "fahrenheit"
        const val K_LOC_NAME = "location_name"
        const val K_LAT = "latitude"
        const val K_LON = "longitude"
        const val K_EVENTS = "show_events"
        const val K_CAL_COMPACT = "calendar_compact"
        const val K_CAL_COLORS = "calendar_color_tags"
        const val K_HIDDEN_CALS = "hidden_calendars"
        const val K_USER = "username"
        const val K_FAVORITES = "favorites"
        const val K_WIDGETS = "home_widgets"
        const val K_COLLAPSED = "collapsed_panels"
        const val K_MUSIC_APP = "music_app"
        const val K_SAVER = "screensaver"
        const val K_SAVER_DELAY = "screensaver_delay"
        const val K_SAVER_STYLE = "screensaver_style"
    }
}
