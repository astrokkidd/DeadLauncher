package com.astrokkidd.deadlauncher.security

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.toStyle
import com.astrokkidd.deadlauncher.ui.components.ScanlineOverlay
import com.astrokkidd.deadlauncher.ui.components.StatusBarVisibility
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.TerminalTheme

/**
 * The gate in front of a locked (non-favorite) or hidden app. Runs in its own task, is excluded from
 * recents and is `noHistory`, so walking away from it throws away all progress —
 * the cooldown starts over next time.
 */
class LockActivity : ComponentActivity() {
    private var targetPackage: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        if (pkg == null) {
            finish()
            return
        }
        targetPackage = pkg
        AppLockState.lockShowingFor = pkg

        val component = intent.getStringExtra(EXTRA_COMPONENT)?.let(ComponentName::unflattenFromString)
        val fromService = intent.getBooleanExtra(EXTRA_FROM_SERVICE, false)
        val needPassword = intent.getBooleanExtra(EXTRA_NEED_PASSWORD, false) || AppGuard.isHidden(pkg)
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        val onSuccess = {
            AppLockState.unlockedPackage = pkg
            // From strict mode the app is already underneath us; just get out of the way.
            if (!fromService) {
                val then = IntentCompat.getParcelableExtra(intent, EXTRA_THEN, Intent::class.java)
                if (then != null) runCatching { startActivity(then) }
                else if (component != null) AppLauncher.start(this, component)
                else packageManager.getLaunchIntentForPackage(pkg)
                    ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            finish()
        }

        // Rules may have changed since this was requested (e.g. the app became a favorite).
        if (!AppGuard.isGuarded(this, pkg)) {
            onSuccess()
            return
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = abort()
        })

        setContent {
            val settings by LauncherApp.instance.settings.state.collectAsStateWithLifecycle()
            StatusBarVisibility(settings.hideStatusBar)
            TerminalTheme(settings.toStyle()) {
                Box(Modifier.fillMaxSize().background(LocalTerminal.current.bg)) {
                    LockScreen(
                        label = label,
                        needPassword = needPassword,
                        onSuccess = onSuccess,
                        onAbort = ::abort,
                    )
                    if (settings.scanlines) ScanlineOverlay()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra(EXTRA_PACKAGE) != targetPackage) {
            setIntent(intent)
            recreate()
        }
    }

    override fun onDestroy() {
        if (AppLockState.lockShowingFor == targetPackage) AppLockState.lockShowingFor = null
        super.onDestroy()
    }

    /** Never fall back into the guarded app: aborting always lands on the home screen. */
    private fun abort() {
        AppLauncher.goHome(this)
        finish()
    }

    companion object {
        private const val EXTRA_PACKAGE = "pkg"
        private const val EXTRA_COMPONENT = "component"
        private const val EXTRA_NEED_PASSWORD = "need_password"
        private const val EXTRA_FROM_SERVICE = "from_service"
        private const val EXTRA_THEN = "then"

        /** @param then what to open once unlocked, instead of the app's main screen */
        fun start(
            context: Context,
            pkg: String,
            component: ComponentName?,
            needPassword: Boolean,
            fromService: Boolean,
            then: Intent? = null,
        ) {
            val intent = Intent(context, LockActivity::class.java)
                .putExtra(EXTRA_PACKAGE, pkg)
                .putExtra(EXTRA_COMPONENT, component?.flattenToString())
                .putExtra(EXTRA_NEED_PASSWORD, needPassword)
                .putExtra(EXTRA_FROM_SERVICE, fromService)
                .putExtra(EXTRA_THEN, then)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
