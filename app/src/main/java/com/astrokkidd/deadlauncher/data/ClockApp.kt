package com.astrokkidd.deadlauncher.data

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.provider.AlarmClock
import android.util.Log
import android.widget.Toast
import com.astrokkidd.deadlauncher.security.AppLauncher

/**
 * The phone's clock app. A bare SHOW_ALARMS intent is unreliable when several clock apps are
 * installed (Samsung Clock and Google Clock, say), so find one app and open it directly.
 *
 * Apps are looked up through LauncherApps, like the APPS page, which works whatever the
 * package-visibility rules of the phone.
 */
object ClockApp {
    private const val TAG = "ClockApp"

    private val KNOWN = listOf(
        "com.sec.android.app.clockpackage", // Samsung Clock
        "com.google.android.deskclock", // Google Clock
        "com.android.deskclock", // AOSP
        "com.oneplus.deskclock",
        "com.coloros.alarmclock", // Oppo / Realme
        "com.android.BBKClock", // Vivo
        "com.huawei.deskclock",
    )

    private fun launchable(context: Context): List<LauncherActivityInfo> =
        runCatching {
            context.getSystemService(LauncherApps::class.java).getActivityList(null, Process.myUserHandle())
        }.getOrDefault(emptyList())

    /** Package of the clock app, or null. */
    fun find(context: Context): String? {
        val apps = launchable(context)
        val pkgs = apps.map { it.componentName.packageName }.toSet()
        val pm = context.packageManager
        val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)

        // 1. The system's own pick, when it has one (not the "android" chooser).
        pm.resolveActivity(alarms, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            ?.takeIf { it in pkgs }?.let { return it }
        // 2. A known stock clock.
        KNOWN.firstOrNull { it in pkgs }?.let { return it }
        // 3. Any app that handles SHOW_ALARMS.
        pm.queryIntentActivities(alarms, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .firstOrNull { it in pkgs }?.let { return it }
        // 4. Any app called "clock".
        return apps.firstOrNull {
            it.label?.toString()?.contains("clock", ignoreCase = true) == true &&
                it.componentName.packageName != context.packageName
        }?.componentName?.packageName
    }

    /** Opens the clock (through the lock, if it applies); says why on screen if it can't. */
    fun open(context: Context) {
        val pkg = find(context)
        if (pkg == null) {
            Log.w(TAG, "no clock app among ${launchable(context).size} launchable apps")
            Toast.makeText(context, "ERR: NO CLOCK APP FOUND", Toast.LENGTH_LONG).show()
            return
        }

        // Its alarms screen if it has one...
        val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS).setPackage(pkg)
        if (context.packageManager.resolveActivity(alarms, 0) != null &&
            AppLauncher.startGuarded(context, alarms)
        ) return

        // ...otherwise its main screen, opened exactly like a tap in the APPS list.
        val app = LauncherAppInfo.of(context, pkg)
        if (app != null) {
            AppLauncher.launch(context, app)
        } else {
            Log.w(TAG, "found $pkg but could not open it")
            Toast.makeText(context, "ERR: CANNOT OPEN $pkg", Toast.LENGTH_LONG).show()
        }
    }
}

/** Builds the APPS list's [AppInfo] for one package. */
internal object LauncherAppInfo {
    fun of(context: Context, pkg: String): AppInfo? =
        runCatching {
            context.getSystemService(LauncherApps::class.java)
                .getActivityList(pkg, Process.myUserHandle())
                .firstOrNull()
                ?.let {
                    AppInfo(
                        label = it.label?.toString() ?: pkg,
                        packageName = pkg,
                        component = it.componentName,
                        user = it.user,
                    )
                }
        }.getOrNull()
}
