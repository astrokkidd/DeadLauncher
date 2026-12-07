package com.astrokkidd.deadlauncher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Whether the system sends the Home button to this launcher. */
object HomeRole {
    fun isDefault(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName
    }

    fun openHomeSettings(context: Context) {
        val intents = listOf(Intent(Settings.ACTION_HOME_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        for (i in intents) {
            if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }

    private const val PREFS = "home_role"
    private const val KEY_ASKED = "asked"

    /** True once per install: used to show the system prompt automatically on first run. */
    fun consumeFirstAsk(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED, false)) return false
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        return true
    }
}

class HomeRoleHandle(val isDefault: Boolean, val request: () -> Unit)

/**
 * Tracks the default-home status (refreshed on every resume) and offers [HomeRoleHandle.request],
 * which shows the system "set as home app" dialog (Android 10+), falling back to the
 * home-app settings page if that dialog is unavailable or dismissed.
 */
@Composable
fun rememberHomeRole(): HomeRoleHandle {
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(HomeRole.isDefault(context)) }
    LifecycleResumeEffect(Unit) {
        isDefault = HomeRole.isDefault(context)
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = HomeRole.isDefault(context)
        if (!isDefault) HomeRole.openHomeSettings(context)
    }
    return HomeRoleHandle(isDefault) {
        val rm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.getSystemService(RoleManager::class.java) else null
        val launched = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && rm != null &&
            rm.isRoleAvailable(RoleManager.ROLE_HOME) &&
            runCatching { launcher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)) }.isSuccess
        if (!launched) HomeRole.openHomeSettings(context)
    }
}
