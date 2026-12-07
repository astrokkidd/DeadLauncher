package com.astrokkidd.deadlauncher.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.security.AppGuard
import com.astrokkidd.deadlauncher.security.AppLockService
import com.astrokkidd.deadlauncher.security.PasswordGate
import com.astrokkidd.deadlauncher.security.SecurityState
import com.astrokkidd.deadlauncher.ui.apps.VaultDialog
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TChoice
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TLabel
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TRule
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.TToggle
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal

/**
 * Admin mode: everything security-related sits behind the master password, and re-locks
 * the moment you swipe away from SYS or the launcher leaves the screen.
 */
@Composable
fun SecuritySection(isActive: Boolean) {
    val sec by LauncherApp.instance.security.state.collectAsStateWithLifecycle()
    val t = LocalTerminal.current
    var unlocked by remember { mutableStateOf(false) }

    LaunchedEffect(isActive) { if (!isActive) unlocked = false }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) unlocked = false }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    SettingsPanel(if (unlocked) "SECURITY :: ADMIN" else "SECURITY :: RESTRICTED", id = "SECURITY") {
        when {
            !sec.hasMaster -> MasterSetup(onDone = { unlocked = true })
            !unlocked -> {
                TText("> ADMIN MODE. MASTER PASSWORD REQUIRED.", color = t.dim)
                Spacer(Modifier.height(6.dp))
                PasswordGate(onSuccess = { unlocked = true })
            }

            else -> SecurityControls(sec, onLock = { unlocked = false })
        }
    }
}

@Composable
private fun MasterSetup(onDone: () -> Unit) {
    val t = LocalTerminal.current
    TText(
        "> NO MASTER PASSWORD SET.\n" +
            "> IT GUARDS ADMIN MODE: ALL SECURITY SETTINGS AND THE VAULT.\n" +
            "> THERE IS NO RECOVERY IF YOU FORGET IT.",
        color = t.dim,
    )
    Spacer(Modifier.height(6.dp))
    NewSecretForm(label = "MASTER PASSWORD", minLength = 4, numeric = false) {
        LauncherApp.instance.security.setMaster(it)
        onDone()
    }
}

@Composable
private fun NewSecretForm(
    label: String,
    minLength: Int,
    maxLength: Int = 64,
    numeric: Boolean,
    onSave: (String) -> Unit,
) {
    val t = LocalTerminal.current
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val type = if (numeric) KeyboardType.NumberPassword else KeyboardType.Password

    fun submit() {
        message = when {
            numeric && !first.all { it.isDigit() } -> "> DIGITS ONLY."
            first.length < minLength -> "> TOO SHORT (MIN $minLength)."
            first != second -> "> ENTRIES DO NOT MATCH."
            else -> {
                onSave(first)
                "> $label SAVED."
            }
        }
        first = ""
        second = ""
    }

    Column {
        TInput(first, { first = it }, placeholder = "NEW $label", password = true, keyboardType = type,
            imeAction = ImeAction.Next, maxLength = maxLength)
        Spacer(Modifier.height(4.dp))
        TInput(second, { second = it }, placeholder = "CONFIRM", password = true, keyboardType = type,
            maxLength = maxLength, onAction = ::submit)
        TButton("SAVE", onClick = ::submit)
        message?.let { TText(it, color = if (it.endsWith("SAVED.")) t.fg else t.alert) }
    }
}

@Composable
private fun StatusLine(name: String, value: String, ok: Boolean) {
    val t = LocalTerminal.current
    Row(Modifier.fillMaxWidth()) {
        TText(name, color = t.dim, modifier = Modifier.weight(1f))
        TText(value, color = if (ok) t.fg else t.alert)
    }
}

@Composable
private fun SubHeader(text: String) {
    Spacer(Modifier.height(8.dp))
    TRule()
    TText(":: $text", size = 22.sp)
}

@Composable
private fun SecurityControls(sec: SecurityState, onLock: () -> Unit) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val apps by app.apps.apps.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var strict by remember { mutableStateOf(AppLockService.isEnabled(context)) }
    var changingMaster by remember { mutableStateOf(false) }
    var showVault by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }

    LifecycleResumeEffect(Unit) {
        strict = AppLockService.isEnabled(context)
        onPauseOrDispose { }
    }

    StatusLine("MASTER PASSWORD", "SET", ok = true)
    StatusLine("FULL LOCK", if (sec.fullLock) "ENGAGED" else "DISENGAGED", ok = sec.fullLock)
    StatusLine("STRICT MODE", if (strict) "ACTIVE" else "OFFLINE", ok = strict)
    StatusLine("FAVORITES / HIDDEN", "${settings.favorites.size} / ${sec.hidden.size}", ok = true)
    StatusLine("FAILED PASSWORDS", "${sec.failedAttempts}", ok = sec.failedAttempts == 0)

    // ---- full lock ----
    SubHeader("FULL LOCK")
    TToggle("LOCK EVERY APP THAT ISN'T A FAVORITE", sec.fullLock) { app.security.setFullLock(it) }
    TText(
        "> LOCKED APPS OPEN ONLY AFTER THE FRICTION BELOW.\n" +
            "> FAVORITES OPEN FREELY. WITH FULL LOCK ON, ADDING A FAVORITE NEEDS THIS PASSWORD.\n" +
            "> REMOVE THE LOCK FROM SINGLE APPS UNDER APP RULES.",
        size = 16.sp,
        color = t.dim,
    )

    // ---- credentials ----
    SubHeader("CREDENTIALS")
    TButton("CHANGE MASTER PASSWORD") { changingMaster = !changingMaster }
    if (changingMaster) {
        NewSecretForm(label = "MASTER PASSWORD", minLength = 4, numeric = false) {
            app.security.setMaster(it)
            changingMaster = false
        }
    }

    // ---- friction ----
    SubHeader("FRICTION")
    TText("> A LOCKED APP OPENS AFTER EVERY PART THAT IS ON, IN THIS ORDER.", size = 16.sp, color = t.dim)
    TToggle("1. FORCED WAIT", sec.waitEnabled) { app.security.setWaitEnabled(it) }
    if (sec.waitEnabled) {
        TChoice(listOf(5, 10, 30, 60, 120), sec.delaySeconds, { "${it}S" }) { app.security.setDelay(it) }
        Spacer(Modifier.height(4.dp))
    }
    TToggle("2. TYPE A CONFESSION", sec.requirePhrase) { app.security.setRequirePhrase(it) }
    TToggle("3. SAFE CRACK", sec.requireGame) { app.security.setRequireGame(it) }
    if (!sec.waitEnabled && !sec.requirePhrase && !sec.requireGame) {
        TText("> ALL FRICTION OFF: LOCKED APPS OPEN STRAIGHT AWAY.", size = 16.sp, color = t.alert)
    }
    TText(
            "> ONE MISSED ALIGNMENT = BACK TO THE START, WAIT INCLUDED.\n" +
            "> EVERY 3RD WRONG PASSWORD = LOCKOUT. 30S, DOUBLING UP TO 1H.\n" +
            "> LEAVING THE LOCK SCREEN RESETS IT.",
        size = 16.sp,
        color = t.dim,
    )

    // ---- strict mode ----
    SubHeader("STRICT MODE")
    TText(
        "> WITHOUT IT, LOCKS ONLY APPLY TO LAUNCHES FROM THIS LAUNCHER.\n" +
            "> WITH IT, LOCKED APPS ARE CAUGHT HOWEVER THEY OPEN: RECENTS, NOTIFICATIONS, LINKS. " +
            "AN UNLOCK LASTS UNTIL YOU LEAVE THE APP OR THE SCREEN TURNS OFF.",
        size = 16.sp,
        color = t.dim,
    )
    TText(
        "> TIP: KEEP THE SYSTEM 'SETTINGS' APP LOCKED SO STRICT MODE CAN'T BE SWITCHED OFF ON A WHIM.\n" +
            "> ANDROID 13+: IF THE SWITCH IS GREYED OUT, OPEN APP INFO FOR DEAD LAUNCHER, ⋮ MENU, " +
            "'ALLOW RESTRICTED SETTINGS'.",
        size = 16.sp,
        color = t.dim,
    )
    TButton(if (strict) "MANAGE ACCESSIBILITY" else "ENABLE STRICT MODE") { AppLockService.openSettings(context) }

    // ---- per-app rules ----
    SubHeader("APP RULES")
    TText(
        "> LOCK: UNTICK TO REMOVE THE LOCK FROM ONE APP. FAVORITES (FAV) ARE ALWAYS OPEN.\n" +
            "> HIDE: MOVES THE APP INTO THE VAULT. TO UNHIDE, OPEN THE VAULT.",
        size = 16.sp,
        color = t.dim,
    )
    TInput(filter, { filter = it }, placeholder = "FILTER APPS")
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        TText("APP", color = t.dim, modifier = Modifier.weight(1f))
        TText("LOCK", color = t.dim)
        Spacer(Modifier.width(14.dp))
        TText("HIDE", color = t.dim)
    }
    val q = filter.trim()
    val rows = apps
        .distinctBy { it.packageName }
        .filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) }
        .sortedByDescending { it.packageName in sec.hidden || it.packageName in sec.unlocked }
    rows.forEach { a ->
        val pkg = a.packageName
        val hidden = pkg in sec.hidden
        val favorite = pkg in settings.favorites
        val exempt = AppGuard.isExempt(context, pkg)
        val locked = sec.fullLock && !favorite && !exempt && pkg !in sec.unlocked
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            TText(a.label, maxLines = 1, modifier = Modifier.weight(1f), color = if (locked || hidden) t.fg else t.dim)
            when {
                favorite -> TText("FAV", color = t.dim, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
                exempt -> TText("---", color = t.faint, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
                else -> CheckCell(pkg !in sec.unlocked, enabled = sec.fullLock) {
                    app.security.setUnlocked(pkg, !it)
                }
            }
            Spacer(Modifier.width(14.dp))
            // One-way: unhiding is done only from inside the vault.
            CheckCell(hidden, enabled = !hidden) { if (it) app.security.setHidden(pkg, true) }
        }
    }
    if (!sec.fullLock) TText("> FULL LOCK IS OFF: NOTHING IS LOCKED.", size = 16.sp, color = t.alert)
    // ---- vault ----
    SubHeader("VAULT")
    TButton("OPEN HIDDEN VAULT") { showVault = true }
    Spacer(Modifier.height(8.dp))
    TButton("EXIT ADMIN MODE", onClick = onLock)

    if (showVault) VaultDialog(requirePassword = false, onDismiss = { showVault = false })
}
@Composable
private fun CheckCell(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalTerminal.current
    TText(
        if (checked) "[X]" else "[ ]",
        color = if (enabled) (if (checked) t.alert else t.fg) else t.faint,
        modifier = Modifier
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 6.dp, vertical = 6.dp),
    )
}
