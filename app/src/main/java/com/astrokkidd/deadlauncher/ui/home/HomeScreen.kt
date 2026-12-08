package com.astrokkidd.deadlauncher.ui.home

import android.Manifest
import android.content.Intent
import android.provider.AlarmClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.astrokkidd.deadlauncher.HomeRole
import com.astrokkidd.deadlauncher.ui.settings.rememberCalendarVersion
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.rememberHomeRole
import com.astrokkidd.deadlauncher.data.AppInfo
import com.astrokkidd.deadlauncher.data.CalEvent
import com.astrokkidd.deadlauncher.data.CalendarRepository
import com.astrokkidd.deadlauncher.data.HomeWidget
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.data.WeatherCodes
import com.astrokkidd.deadlauncher.data.WeatherApp
import com.astrokkidd.deadlauncher.data.ClockApp
import com.astrokkidd.deadlauncher.security.AppLauncher
import com.astrokkidd.deadlauncher.ui.components.BlinkCursor
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TDialog
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TRule
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.terminalRow
import com.astrokkidd.deadlauncher.ui.theme.DigitalFont
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
fun HomeScreen(onNavigate: (Int) -> Unit) {
    val settings by LauncherApp.instance.settings.state.collectAsStateWithLifecycle()
    val t = LocalTerminal.current
    val scroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        TText("DEAD//OS v1.0  ::  TTY1  ::  ONLINE", size = 16.sp, color = t.dim)
        DefaultHomeWarning()
        if (settings.widgets.isEmpty()) {
            TText("> NO WIDGETS LOADED.\n> ADD SOME IN SYS > HOME SCREEN.", color = t.dim, modifier = Modifier.padding(vertical = 12.dp))
        }
        settings.widgets.forEach { w ->
            key(w) {
                when (w) {
                    HomeWidget.CLOCK -> ClockPanel(settings)
                    HomeWidget.WEATHER -> WeatherPanel(settings)
                    HomeWidget.CALENDAR -> CalendarPanel(settings)
                    HomeWidget.FAVORITES -> FavoritesPanel(settings)
                    HomeWidget.BATTERY -> BatteryPanel()
                    HomeWidget.MUSIC -> MusicPanel(settings)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TerminalPrompt(settings.username, scroll, onNavigate)
    }
}

/** Current time, ticking on the second while the launcher is visible. */
@Composable
private fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = LocalDateTime.now()
                delay(1000L - System.currentTimeMillis() % 1000L)
            }
        }
    }
    return now
}

@Composable
private fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                today = LocalDate.now()
                delay(30_000)
            }
        }
    }
    return today
}

/** Seven-segment digits with unlit "88:88" ghost segments behind them, like a real LCD. */
@Composable
internal fun SegmentText(text: String, size: TextUnit, modifier: Modifier = Modifier) {
    val t = LocalTerminal.current
    val ghost = text.map { if (it.isDigit() || it == '!') '8' else it }.joinToString("")
    Box(modifier) {
        TText(ghost, size = size, font = DigitalFont, color = t.faint.copy(alpha = 0.12f), scaled = false, glow = false)
        TText(text, size = size, font = DigitalFont, scaled = false)
    }
}

@Composable
private fun ClockPanel(settings: LauncherSettings) {
    val context = LocalContext.current
    val now = rememberNow()
    val hour = if (settings.use24h) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
    // In DSEG fonts '!' is a blank the width of a digit, so 12h times stay aligned.
    val hh = if (settings.use24h) "%02d".format(hour) else hour.toString().padStart(2, '!')
    val mm = "%02d".format(now.minute)

    TPanel(
        "SYS.CLOCK",
        Modifier.clickable {
            ClockApp.open(context)
        },
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            SegmentText("$hh:$mm", 52.sp)
            if (settings.showSeconds) {
                Spacer(Modifier.width(8.dp))
                SegmentText("%02d".format(now.second), 24.sp, Modifier.padding(bottom = 4.dp))
            }
            if (!settings.use24h) {
                Spacer(Modifier.width(8.dp))
                TText(if (now.hour < 12) "AM" else "PM", size = 22.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        TText(
            now.format(DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy", Locale.getDefault())).uppercase(),
            size = 22.sp,
        )
    }
}

@Composable
private fun WeatherPanel(settings: LauncherSettings) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val state by app.weather.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val lat = settings.latitude
    val lon = settings.longitude

    if (lat != null && lon != null) {
        LaunchedEffect(lat, lon) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    app.weather.refresh(lat, lon)
                    delay(15 * 60_000L)
                }
            }
        }
    }

    fun temp(c: Double) = if (settings.fahrenheit) "%.0f°F".format(c * 9 / 5 + 32) else "%.0f°C".format(c)
    val place = settings.locationName?.substringBefore(',')?.take(18)?.uppercase() ?: "NO SIGNAL"

    TPanel(
        "WEATHER :: $place",
        Modifier.terminalRow(
            onClick = { WeatherApp.open(context) },
            onLongClick = {
                if (lat != null && lon != null) scope.launch { app.weather.refresh(lat, lon, force = true) }
            },
        ),
    ) {
        val w = state.data
        when {
            lat == null || lon == null ->
                TText("> LOCATION NOT CONFIGURED.\n> SET ONE IN SYS > WEATHER.", color = t.dim)

            w == null ->
                TText(if (state.loading) "> ACQUIRING SIGNAL..." else "> ${state.error ?: "NO DATA"}", color = t.dim)

            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        WeatherCodes.art(w.code).forEach { TText(it, size = 18.sp, maxLines = 1, scaled = false) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        TText("${temp(w.tempC)} ${WeatherCodes.describe(w.code)}", size = 26.sp)
                        TText("HI ${temp(w.maxC)}  LO ${temp(w.minC)}", color = t.dim)
                        val wind = if (settings.fahrenheit) "%.0f MPH".format(w.windKmh * 0.621371)
                        else "%.0f KM/H".format(w.windKmh)
                        TText("WIND $wind  HUM ${w.humidity}%", color = t.dim)
                    }
                }
                val synced = Instant.ofEpochMilli(w.fetchedAt).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern(if (settings.use24h) "HH:mm" else "h:mma"))
                TText(
                    "LAST SYNC $synced" + (if (state.loading) " ..." else " :: HOLD TO SYNC") + (state.error?.let { " // $it" } ?: ""),
                    size = 16.sp,
                    color = t.faint,
                )
            }
        }
    }
}

@Composable
private fun CalendarPanel(settings: LauncherSettings) {
    val context = LocalContext.current
    val t = LocalTerminal.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val today = rememberToday()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var hasPermission by remember { mutableStateOf(CalendarRepository.hasPermission(context)) }
    var eventDays by remember { mutableStateOf(emptySet<Int>()) }
    var upcoming by remember { mutableStateOf(emptyList<CalEvent>()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    // COMPACT drops the month grid and keeps only the events, which it therefore always shows.
    val compact = settings.calendarCompact
    val showEvents = compact || settings.showEvents

    val calendarVersion = rememberCalendarVersion(hasPermission)
    LaunchedEffect(month, hasPermission, showEvents, settings.hiddenCalendars, calendarVersion) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            hasPermission = CalendarRepository.hasPermission(context)
            if (hasPermission && showEvents) {
                eventDays = CalendarRepository.daysWithEvents(context, month, settings.hiddenCalendars)
                upcoming = CalendarRepository.upcoming(context, settings.hiddenCalendars)
            } else {
                eventDays = emptySet()
                upcoming = emptyList()
            }
        }
    }

    TPanel(if (compact) "CALENDAR :: UPCOMING" else "CALENDAR", Modifier.clickable { CalendarRepository.openCalendarApp(context) }) {
        if (!compact) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TText("<<", modifier = Modifier.clickable { month = month.minusMonths(1) }.padding(horizontal = 8.dp, vertical = 4.dp))
                TText(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())).uppercase(),
                    align = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .terminalRow(
                            onClick = { CalendarRepository.openCalendarApp(context) },
                            onLongClick = { month = YearMonth.now() },
                        ),
                )
                TText(">>", modifier = Modifier.clickable { month = month.plusMonths(1) }.padding(horizontal = 8.dp, vertical = 4.dp))
            }

            val firstDow = WeekFields.of(Locale.getDefault()).firstDayOfWeek
            Row(Modifier.padding(top = 4.dp)) {
                repeat(7) { i ->
                    TText(
                        firstDow.plus(i.toLong()).getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
                            .take(2).uppercase(),
                        modifier = Modifier.weight(1f),
                        align = TextAlign.Center,
                        size = 16.sp,
                        color = t.faint,
                    )
                }
            }
            val offset = (month.atDay(1).dayOfWeek.value - firstDow.value + 7) % 7
            val cells: List<Int?> = List(offset) { null } + (1..month.lengthOfMonth()).toList()
            val isThisMonth = month == YearMonth.from(today)
            cells.chunked(7).forEach { week ->
                Row {
                    repeat(7) { i ->
                        val day = week.getOrNull(i)
                        Box(Modifier.weight(1f).padding(1.dp), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val isToday = isThisMonth && day == today.dayOfMonth
                                val hasEvents = day in eventDays
                                TText(
                                    "%2d".format(day),
                                    color = when {
                                        isToday -> t.bg
                                        hasEvents -> t.fg
                                        else -> t.dim.copy(alpha = 0.45f)
                                    },
                                    glow = hasEvents && !isToday,
                                    modifier = (if (isToday) Modifier.background(t.fg) else Modifier)
                                        .padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showEvents) {
            if (!compact) TRule()
            when {
                !hasPermission -> TButton("GRANT CALENDAR ACCESS") {
                    permission.launch(Manifest.permission.READ_CALENDAR)
                }

                upcoming.isEmpty() -> TText("> NO EVENTS IN THE NEXT 7 DAYS", color = t.dim)
                else -> upcoming.forEach { e ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { CalendarRepository.openEvent(context, e) }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Tag in the calendar's colour, so events from several calendars can be told apart.
                        TText("█", color = if (settings.calendarColorTags) Color(e.color).copy(alpha = 1f) else t.fg, glow = !settings.calendarColorTags)
                        TText(" " + describeEvent(e, today, settings.use24h), maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun describeEvent(e: CalEvent, today: LocalDate, use24h: Boolean): String {
    val date = e.startDate.let { if (e.allDay && it.isBefore(today)) today else it }
    val day = when (date) {
        today -> "TODAY"
        today.plusDays(1) -> "TMRW "
        else -> date.format(DateTimeFormatter.ofPattern("EEE dd", Locale.getDefault())).uppercase()
    }
    val time = if (e.allDay) "ALL-DAY" else Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mma")).uppercase()
    return "$day $time ${e.title}"
}

@Composable
private fun FavoritesPanel(settings: LauncherSettings) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val apps by app.apps.apps.collectAsStateWithLifecycle()
    val security by app.security.state.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<AppInfo?>(null) }

    val favorites = remember(settings.favorites, apps, security.hidden) {
        settings.favorites
            .filter { it !in security.hidden }
            .mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
    }

    TPanel("FAVORITES") {
        if (favorites.isEmpty()) {
            TText("> NO FAVORITES LOADED.\n> LONG-PRESS AN APP IN [APPS] TO ADD ONE.", color = t.dim)
        }
        favorites.forEachIndexed { i, a ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .terminalRow(onClick = { AppLauncher.launch(context, a) }, onLongClick = { menuFor = a })
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TText("%02d".format(i + 1), size = 22.sp, color = t.dim)
                TText("  > ${a.label}", size = 24.sp, maxLines = 1, modifier = Modifier.weight(1f))
            }
        }
    }

    menuFor?.let { a ->
        TDialog(onDismiss = { menuFor = null }, title = a.label.uppercase()) {
            TButton("MOVE UP") { app.settings.moveFavorite(a.packageName, -1) }
            TButton("MOVE DOWN") { app.settings.moveFavorite(a.packageName, 1) }
            TButton("REMOVE FROM FAVORITES") {
                app.settings.toggleFavorite(a.packageName)
                menuFor = null
            }
            TButton("CANCEL") { menuFor = null }
        }
    }
}

/** Nags until the system routes the Home button here; asks automatically on first run. */
@Composable
private fun DefaultHomeWarning() {
    val context = LocalContext.current
    val t = LocalTerminal.current
    val home = rememberHomeRole()
    LaunchedEffect(Unit) {
        if (!HomeRole.isDefault(context) && HomeRole.consumeFirstAsk(context)) home.request()
    }
    if (!home.isDefault) {
        TText(
            "> WARN: NOT THE DEFAULT HOME APP.\n> HOME BUTTON BYPASSES DEAD//OS. TAP TO FIX.",
            color = t.alert,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { home.request() }
                .padding(vertical = 6.dp),
        )
    }
}
