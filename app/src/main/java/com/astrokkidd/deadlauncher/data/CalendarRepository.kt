package com.astrokkidd.deadlauncher.data

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.astrokkidd.deadlauncher.security.AppLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

data class CalEvent(
    val eventId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val calendarId: Long,
    /** ARGB display colour of the event (or its calendar). */
    val color: Int,
) {
    /** All-day events are stored at UTC midnight; timed events in local time. */
    val startDate: LocalDate
        get() = Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()

    val endDate: LocalDate
        get() = if (allDay) Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
        else Instant.ofEpochMilli(maxOf(begin, end - 1)).atZone(ZoneId.systemDefault()).toLocalDate()
}

/** A calendar known to the system calendar provider (Google, Exchange, local, ...). */
data class CalInfo(
    val id: Long,
    val name: String,
    val accountName: String,
    val accountType: String,
    val color: Int,
    /** Whether the account's sync adapter downloads this calendar's events to the device. */
    val synced: Boolean,
    /** Whether calendar apps show it (the provider leaves hidden calendars out of event queries). */
    val visible: Boolean,
) {
    val isGoogle get() = accountType == GOOGLE_ACCOUNT_TYPE
    val isLocal get() = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
    val accountLabel
        get() = when {
            isGoogle -> "GOOGLE"
            isLocal -> "LOCAL"
            accountType.contains("exchange", ignoreCase = true) -> "EXCHANGE"
            else -> accountType.substringAfterLast('.').uppercase()
        }
}

const val GOOGLE_ACCOUNT_TYPE = "com.google"

object CalendarRepository {
    /** Account name used for calendars created by this launcher. */
    const val LOCAL_ACCOUNT = "Dead Launcher"
    private val PROJECTION = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.CALENDAR_ID,
        CalendarContract.Instances.DISPLAY_COLOR,
    )

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private suspend fun query(context: Context, begin: Long, end: Long, hidden: Set<Long>): List<CalEvent> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        val out = mutableListOf<CalEvent>()
        runCatching {
            CalendarContract.Instances.query(context.contentResolver, PROJECTION, begin, end)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getLong(5) in hidden) continue
                    out += CalEvent(
                        eventId = c.getLong(0),
                        title = c.getString(1)?.ifBlank { null } ?: "(untitled)",
                        begin = c.getLong(2),
                        end = c.getLong(3),
                        allDay = c.getInt(4) == 1,
                        calendarId = c.getLong(5),
                        color = c.getInt(6),
                    )
                }
            }
        }
        out.sortedBy { it.begin }
    }

    suspend fun upcoming(context: Context, hidden: Set<Long>, limit: Int = 5): List<CalEvent> {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        return query(context, now - DAY_MS, now + 7 * DAY_MS, hidden)
            .filter { if (it.allDay) !it.endDate.isBefore(today) else it.end > now }
            .take(limit)
    }

    suspend fun daysWithEvents(context: Context, month: YearMonth, hidden: Set<Long>): Set<Int> {
        val zone = ZoneId.systemDefault()
        val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val days = mutableSetOf<Int>()
        for (e in query(context, start - DAY_MS, end + DAY_MS, hidden)) {
            var d = e.startDate
            val last = e.endDate
            var guard = 0
            while (!d.isAfter(last) && guard++ < 62) {
                if (YearMonth.from(d) == month) days += d.dayOfMonth
                d = d.plusDays(1)
            }
        }
        return days
    }

    fun openEvent(context: Context, e: CalEvent) {
        val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
        AppLauncher.startGuarded(context, intent)
    }

    fun openCalendarApp(context: Context) {
        val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
            .appendPath(System.currentTimeMillis().toString()).build()
        AppLauncher.startGuarded(context, Intent(Intent.ACTION_VIEW, uri))
    }

    fun canWrite(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    suspend fun calendars(context: Context): List<CalInfo> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.SYNC_EVENTS,
            CalendarContract.Calendars.VISIBLE,
        )
        val out = mutableListOf<CalInfo>()
        runCatching {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    out += CalInfo(
                        id = c.getLong(0),
                        name = c.getString(1)?.ifBlank { null } ?: "(unnamed)",
                        accountName = c.getString(2) ?: "",
                        accountType = c.getString(3) ?: "",
                        color = c.getInt(4),
                        synced = c.getInt(5) == 1,
                        visible = c.getInt(6) == 1,
                    )
                }
            }
        }
        out.sortedWith(compareBy({ !it.isGoogle }, { it.accountName.lowercase() }, { it.name.lowercase() }))
    }

    /**
     * Makes a calendar's events available on the device: turns on sync (Google downloads it on
     * the next sync) and visibility. Needs WRITE_CALENDAR.
     */
    suspend fun enableOnDevice(context: Context, cal: CalInfo): Boolean = withContext(Dispatchers.IO) {
        if (cal.synced && cal.visible) return@withContext true
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.VISIBLE, 1)
        }
        val ok = runCatching {
            context.contentResolver.update(
                ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, cal.id), values, null, null,
            ) > 0
        }.getOrDefault(false)
        if (ok && !cal.synced) requestSync(listOf(cal))
        ok
    }

    /** Creates a calendar stored only on this device. Needs WRITE_CALENDAR. */
    suspend fun createLocal(context: Context, name: String, color: Int): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, name)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, name)
            put(CalendarContract.Calendars.CALENDAR_COLOR, color)
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
        }
        runCatching { context.contentResolver.insert(localUri(LOCAL_ACCOUNT), values) != null }.getOrDefault(false)
    }

    /** Deletes a local calendar and all its events. Synced calendars are managed by their account. */
    suspend fun deleteLocal(context: Context, cal: CalInfo): Boolean = withContext(Dispatchers.IO) {
        if (!cal.isLocal) return@withContext false
        runCatching {
            context.contentResolver.delete(ContentUris.withAppendedId(localUri(cal.accountName), cal.id), null, null) > 0
        }.getOrDefault(false)
    }

    /** Local calendars can only be created/deleted through the sync-adapter interface. */
    private fun localUri(account: String) = CalendarContract.Calendars.CONTENT_URI.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, account)
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        .build()

    /** Asks each account's sync adapter to sync now (e.g. after adding a calendar). */
    fun requestSync(cals: List<CalInfo>) {
        cals.filter { !it.isLocal && it.accountName.isNotEmpty() }
            .map { it.accountName to it.accountType }.distinct()
            .forEach { (name, type) ->
                val extras = Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                }
                runCatching { ContentResolver.requestSync(Account(name, type), CalendarContract.AUTHORITY, extras) }
            }
    }

    /** Opens the system "add account" flow for a Google account, whose calendars then sync here. */
    fun addGoogleAccount(context: Context) {
        val add = Intent(Settings.ACTION_ADD_ACCOUNT)
            .putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf(GOOGLE_ACCOUNT_TYPE))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(add) }.isFailure) {
            runCatching { context.startActivity(Intent(Settings.ACTION_SYNC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** Google Calendar (app) is where other people's / shared / holiday calendars are subscribed to. */
    fun openGoogleCalendar(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.calendar") ?: return false
        return AppLauncher.startGuarded(context, launch)
    }

    /** Opens the web page for adding calendars to a Google account. */
    fun openGoogleCalendarWeb(context: Context) {
        val uri = android.net.Uri.parse("https://calendar.google.com/calendar/u/0/r/settings/addcalendar")
        AppLauncher.startGuarded(context, Intent(Intent.ACTION_VIEW, uri))
    }

    private const val DAY_MS = 24 * 60 * 60_000L
}
