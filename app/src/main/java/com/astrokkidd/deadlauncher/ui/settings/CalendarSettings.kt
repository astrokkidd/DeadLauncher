package com.astrokkidd.deadlauncher.ui.settings

import android.Manifest
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.data.CalInfo
import com.astrokkidd.deadlauncher.data.CalendarRepository
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TChoice
import com.astrokkidd.deadlauncher.ui.components.TDialog
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TLabel
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.TToggle
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.TermColor
import kotlinx.coroutines.launch

/** Bumps whenever the calendar provider's data changes (sync, edits, calendars added/removed). */
@Composable
fun rememberCalendarVersion(enabled: Boolean): Int {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                version++
            }
        }
        val ok = runCatching {
            context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        }.isSuccess
        onDispose { if (ok) context.contentResolver.unregisterContentObserver(observer) }
    }
    return version
}

private val CAL_PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarSection(settings: LauncherSettings) {
    val context = LocalContext.current
    val t = LocalTerminal.current
    val store = LauncherApp.instance.settings
    val scope = rememberCoroutineScope()

    var granted by remember { mutableStateOf(CalendarRepository.hasPermission(context)) }
    var canWrite by remember { mutableStateOf(CalendarRepository.canWrite(context)) }
    var calendars by remember { mutableStateOf(emptyList<CalInfo>()) }
    var status by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CalInfo?>(null) }
    var resumes by remember { mutableIntStateOf(0) }
    /** Runs once write access is granted (writes ask for it on first use). */
    var pendingWrite by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = CalendarRepository.hasPermission(context)
        canWrite = CalendarRepository.canWrite(context)
        if (canWrite) pendingWrite?.invoke() else if (pendingWrite != null) status = "> WRITE ACCESS DENIED."
        pendingWrite = null
    }
    fun withWrite(action: () -> Unit) {
        if (CalendarRepository.canWrite(context)) action()
        else {
            pendingWrite = action
            permissions.launch(CAL_PERMISSIONS)
        }
    }

    LifecycleResumeEffect(Unit) {
        granted = CalendarRepository.hasPermission(context)
        canWrite = CalendarRepository.canWrite(context)
        resumes++
        onPauseOrDispose { }
    }
    val version = rememberCalendarVersion(granted)
    LaunchedEffect(granted, version, resumes) {
        calendars = if (granted) CalendarRepository.calendars(context) else emptyList()
    }

    fun setShown(cal: CalInfo, show: Boolean) {
        store.update {
            it.copy(hiddenCalendars = if (show) it.hiddenCalendars - cal.id else it.hiddenCalendars + cal.id)
        }
        // Showing a calendar that isn't on the device yet: switch on its sync so events arrive.
        if (show && (!cal.synced || !cal.visible)) withWrite {
            scope.launch {
                status = if (CalendarRepository.enableOnDevice(context, cal)) {
                    if (cal.synced) "> ${cal.name.uppercase()}: VISIBLE." else "> ${cal.name.uppercase()}: SYNC ENABLED. EVENTS ARRIVE ON NEXT SYNC."
                } else "> COULD NOT ENABLE ${cal.name.uppercase()}. TURN ON ITS SYNC IN THE CALENDAR APP."
            }
        }
    }

    SettingsPanel("CALENDAR") {
        TLabel("HOME LAYOUT")
        TChoice(listOf(false, true), settings.calendarCompact, { if (it) "COMPACT" else "FULL" }) { v ->
            store.update { it.copy(calendarCompact = v) }
        }
        TText(
            if (settings.calendarCompact) "> UPCOMING EVENTS ONLY, NO MONTH GRID." else "> MONTH GRID, WITH UPCOMING EVENTS BELOW IF ON.",
            size = 16.sp,
            color = t.dim,
        )
        if (!settings.calendarCompact) {
            TToggle("SHOW UPCOMING EVENTS", settings.showEvents) { v -> store.update { it.copy(showEvents = v) } }
        }
        TLabel("EVENT TAGS")
        TChoice(listOf(true, false), settings.calendarColorTags, { if (it) "CALENDAR COLOURS" else "TEXT COLOUR" }) { v ->
            store.update { it.copy(calendarColorTags = v) }
        }
        TText(
            "> THE █ BEFORE EACH EVENT: ITS CALENDAR'S OWN COLOUR, OR PLAIN TO MATCH THE THEME.",
            size = 16.sp,
            color = t.dim,
        )
        Spacer(Modifier.height(4.dp))
        TText("> CALENDAR ACCESS: ${if (granted) "GRANTED" else "DENIED"}", color = if (granted) t.dim else t.alert)
        if (!granted) {
            TButton("GRANT ACCESS") { permissions.launch(CAL_PERMISSIONS) }
            return@SettingsPanel
        }

        TLabel("CALENDARS :: TAP TO SHOW / HIDE ON HOME")
        if (calendars.isEmpty()) {
            TText("> NO CALENDARS ON THIS DEVICE.\n> ADD A GOOGLE ACCOUNT OR A LOCAL CALENDAR.", color = t.dim)
        }
        calendars.groupBy { it.accountLabel to it.accountName }.forEach { (account, cals) ->
            TText("// ${account.first} :: ${account.second}", size = 16.sp, color = t.dim, maxLines = 1,
                modifier = Modifier.padding(top = 8.dp))
            cals.forEach { cal ->
                val shown = cal.id !in settings.hiddenCalendars
                val onDevice = cal.synced && cal.visible
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { setShown(cal, !(shown && onDevice)) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TText(if (shown && onDevice) "[X] " else "[ ] ")
                    TText("█", color = Color(cal.color).copy(alpha = 1f), glow = false)
                    Spacer(Modifier.width(6.dp))
                    TText(cal.name, maxLines = 1, modifier = Modifier.weight(1f),
                        color = if (shown && onDevice) t.fg else t.dim)
                    when {
                        !cal.synced -> TText("NOT SYNCED", size = 14.sp, color = t.faint)
                        !cal.visible -> TText("HIDDEN", size = 14.sp, color = t.faint)
                    }
                    if (cal.isLocal) TButton("DEL", size = 16.sp) { deleting = cal }
                }
            }
        }
        status?.let { TText(it, size = 16.sp, color = t.dim, modifier = Modifier.padding(top = 4.dp)) }

        TLabel("ADD / REMOVE")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TButton("+ GOOGLE ACCOUNT") { CalendarRepository.addGoogleAccount(context) }
            TButton("+ LOCAL CALENDAR") { withWrite { creating = true } }
            TButton("SYNC NOW") {
                CalendarRepository.requestSync(calendars)
                status = "> SYNC REQUESTED."
            }
            TButton("SUBSCRIBE (WEB)") { CalendarRepository.openGoogleCalendarWeb(context) }
            TButton("GOOGLE CALENDAR APP") {
                if (!CalendarRepository.openGoogleCalendar(context)) status = "> GOOGLE CALENDAR APP NOT INSTALLED."
            }
        }
        TText(
            "> GOOGLE CALENDARS COME FROM GOOGLE ACCOUNTS ON THIS PHONE. SHARED, HOLIDAY AND OTHER " +
                "PEOPLE'S CALENDARS ARE ADDED TO YOUR ACCOUNT VIA SUBSCRIBE (WEB), THEN APPEAR HERE AFTER A SYNC. " +
                "HIDING ONE HERE ONLY HIDES IT FROM DEAD//OS.",
            size = 14.sp,
            color = t.faint,
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    if (creating) {
        NewLocalCalendarDialog(
            onDismiss = { creating = false },
            onCreate = { name, color ->
                creating = false
                scope.launch {
                    status = if (CalendarRepository.createLocal(context, name, color)) "> CREATED ${name.uppercase()}."
                    else "> COULD NOT CREATE CALENDAR."
                }
            },
        )
    }
    deleting?.let { cal ->
        TDialog(onDismiss = { deleting = null }, title = "DELETE ${cal.name.uppercase()}?") {
            TText("> THIS ERASES THE CALENDAR AND ALL OF ITS EVENTS FROM THIS PHONE. THERE IS NO UNDO.", color = t.alert)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                TButton("DELETE") {
                    deleting = null
                    withWrite {
                        scope.launch {
                            status = if (CalendarRepository.deleteLocal(context, cal)) {
                                store.update { it.copy(hiddenCalendars = it.hiddenCalendars - cal.id) }
                                "> DELETED ${cal.name.uppercase()}."
                            } else "> COULD NOT DELETE ${cal.name.uppercase()}."
                        }
                    }
                }
                TButton("CANCEL") { deleting = null }
            }
        }
    }
}

@Composable
private fun NewLocalCalendarDialog(onDismiss: () -> Unit, onCreate: (String, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(TermColor.CYAN) }
    TDialog(onDismiss = onDismiss, title = "NEW LOCAL CALENDAR") {
        TText("> STORED ON THIS PHONE ONLY. NOT BACKED UP OR SYNCED.", size = 16.sp, color = LocalTerminal.current.dim)
        TLabel("NAME")
        TInput(name, { name = it.take(40) }, placeholder = "e.g. GYM", onAction = {
            if (name.isNotBlank()) onCreate(name.trim(), color.argb.toInt())
        })
        TLabel("COLOUR")
        TChoice(TermColor.entries, color, { it.label }) { color = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            TButton("CREATE", enabled = name.isNotBlank()) { onCreate(name.trim(), color.argb.toInt()) }
            TButton("CANCEL", onClick = onDismiss)
        }
    }
}
