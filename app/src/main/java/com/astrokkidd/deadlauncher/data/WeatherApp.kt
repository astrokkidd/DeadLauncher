package com.astrokkidd.deadlauncher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.astrokkidd.deadlauncher.security.AppLauncher

/** Android has no standard "open weather" intent, so look for the phone maker's weather app. */
object WeatherApp {
    /** Known stock weather apps, most common first. */
    private val KNOWN = listOf(
        "com.sec.android.daemonapp", // Samsung Weather
        "com.google.android.apps.weather", // Pixel Weather
        "com.miui.weather2", // Xiaomi
        "net.oneplus.weather",
        "com.oneplus.weather",
        "com.coloros.weather2", // Oppo / Realme
        "com.huawei.android.totemweather",
        "com.motorola.weather",
    )

    /** Package of the installed weather app, or null. */
    fun find(context: Context): String? {
        val pm = context.packageManager
        KNOWN.firstOrNull { pm.getLaunchIntentForPackage(it) != null }?.let { return it }
        // Otherwise any launchable app with "weather" in its name.
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            .firstOrNull { it.loadLabel(pm).toString().contains("weather", ignoreCase = true) }
            ?.activityInfo?.packageName
            ?.takeIf { it != context.packageName }
    }

    /** Opens the weather app (through the lock, if it applies), or a web forecast if there is none. */
    fun open(context: Context) {
        val intent = find(context)?.let { context.packageManager.getLaunchIntentForPackage(it) }
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=weather"))
        AppLauncher.startGuarded(context, intent)
    }
}
