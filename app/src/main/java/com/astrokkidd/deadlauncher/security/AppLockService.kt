package com.astrokkidd.deadlauncher.security

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.astrokkidd.deadlauncher.LauncherApp

/**
 * Strict mode. Without it, locks only apply to launches from this launcher. With it, any
 * locked (non-favorite, with FULL LOCK on) or hidden app that reaches the foreground — from recents, a notification, a link,
 * another launcher — gets the lock screen put in front of it.
 *
 * An unlock lasts only while you stay in that app: switching to another app, going home
 * or turning the screen off re-arms the lock.
 */
class AppLockService : AccessibilityService() {
    private val activityCache = HashMap<String, Boolean>()
    private var foreground: String? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> AppLockState.unlockedPackage = null
                // Back from the keyguard while still inside a guarded app: lock it again.
                Intent.ACTION_USER_PRESENT -> foreground?.let(::check)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        // Ignore keyboards, toasts, system dialogs and other non-activity windows.
        if (!isActivity(pkg, cls)) return
        if (pkg == packageName && cls == LockActivity::class.java.name) return
        foreground = pkg
        check(pkg)
    }

    private fun check(pkg: String) {
        if (pkg == packageName) {
            AppLockState.unlockedPackage = null
            return
        }
        // Only real, launchable apps are gated: system dialogs, permission prompts, share sheets
        // and the like belong to non-launchable packages and pass through.
        val launchable = LauncherApp.instance.apps.apps.value.any { it.packageName == pkg }
        if (!launchable || !AppGuard.isGuarded(this, pkg)) {
            AppLockState.unlockedPackage = null
            return
        }
        // Over the system lock screen (alarm, incoming call...) the device's own lock applies.
        if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        if (pkg == AppLockState.unlockedPackage || pkg == AppLockState.lockShowingFor) return
        AppLockState.unlockedPackage = null
        LockActivity.start(this, pkg, component = null, needPassword = AppGuard.isHidden(pkg), fromService = true)
    }

    private fun isActivity(pkg: String, cls: String): Boolean = activityCache.getOrPut("$pkg/$cls") {
        try {
            packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    override fun onInterrupt() {}

    companion object {
        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, AppLockService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        fun openSettings(context: Context) = runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
