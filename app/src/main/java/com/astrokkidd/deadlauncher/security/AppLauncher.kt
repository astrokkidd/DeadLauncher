package com.astrokkidd.deadlauncher.security

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.telecom.TelecomManager
import android.widget.Toast
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.data.AppInfo

/** In-memory unlock state shared by the launcher, the lock screen and the strict-mode service. */
object AppLockState {
    /** The guarded app the user has just unlocked; cleared as soon as they leave it. */
    @Volatile
    var unlockedPackage: String? = null

    /** The app the lock screen is currently guarding, so the service doesn't stack duplicates. */
    @Volatile
    var lockShowingFor: String? = null
}

/**
 * Who gets gated. With FULL LOCK on, every launchable app that isn't a favorite (or unlocked in
 * admin mode) is locked
 * (alignment game); hidden apps additionally need the master password unless opened from
 * the vault.
 */
object AppGuard {
    /** Never gated: this launcher, and the phone app so calls can always be made and answered. */
    fun isExempt(context: Context, pkg: String): Boolean =
        pkg == context.packageName || pkg == defaultDialer(context)

    fun isHidden(pkg: String) = pkg in LauncherApp.instance.security.state.value.hidden

    fun isLocked(context: Context, pkg: String): Boolean {
        val sec = LauncherApp.instance.security.state.value
        return sec.fullLock && pkg !in sec.unlocked &&
            pkg !in LauncherApp.instance.settings.state.value.favorites && !isExempt(context, pkg)
    }

    fun isGuarded(context: Context, pkg: String) = !isExempt(context, pkg) && (isHidden(pkg) || isLocked(context, pkg))

    private fun defaultDialer(context: Context): String? =
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
}

/** Every app launch from the launcher goes through here so locks can't be skipped. */
object AppLauncher {

    /** @param viaVault opened from the vault, which already took the password and the game */
    fun launch(context: Context, app: AppInfo, viaVault: Boolean = false) {
        val pkg = app.packageName
        if (!viaVault && AppGuard.isGuarded(context, pkg)) {
            LockActivity.start(context, pkg, app.component, needPassword = AppGuard.isHidden(pkg), fromService = false)
        } else {
            // A hidden app opened from the (already unlocked) vault shouldn't be re-gated by strict mode.
            if (viaVault) AppLockState.unlockedPackage = app.packageName
            start(context, app.component, app.user)
        }
    }

    /**
     * Starts an intent that lands in another app (alarms, a calendar event, a web page...),
     * through the lock screen if that app is guarded, so shortcuts can't skip FULL LOCK.
     */
    fun startGuarded(context: Context, intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pkg = intent.`package`
            ?: context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        // Only real apps are gated, as in AppLockService. When several apps could handle the intent
        // this resolves to Android's own chooser ("android"), which must not be locked; the app
        // picked from it is still gated by the service if it is locked.
        val launchable = pkg != null && LauncherApp.instance.apps.apps.value.any { it.packageName == pkg }
        if (launchable && AppGuard.isGuarded(context, pkg!!)) {
            LockActivity.start(context, pkg, component = null, needPassword = AppGuard.isHidden(pkg), fromService = false, then = intent)
            return true
        }
        return runCatching { context.startActivity(intent) }
            .onFailure { android.util.Log.w("AppLauncher", "could not start $intent", it) }
            .isSuccess
    }

    fun start(context: Context, component: ComponentName, user: UserHandle = Process.myUserHandle()) {
        try {
            context.getSystemService(LauncherApps::class.java).startMainActivity(component, user, null, null)
        } catch (e: Exception) {
            val intent = context.packageManager.getLaunchIntentForPackage(component.packageName)
            if (intent != null) context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else Toast.makeText(context, "ERR: CANNOT EXECUTE ${component.packageName}", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppInfo(context: Context, pkg: String) = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun uninstall(context: Context, pkg: String) = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun goHome(context: Context) = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
