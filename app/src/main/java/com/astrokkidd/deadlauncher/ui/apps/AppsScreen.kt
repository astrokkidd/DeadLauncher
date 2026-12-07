package com.astrokkidd.deadlauncher.ui.apps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.data.AppInfo
import com.astrokkidd.deadlauncher.security.AlignGame
import com.astrokkidd.deadlauncher.security.AppGuard
import com.astrokkidd.deadlauncher.security.AppLauncher
import com.astrokkidd.deadlauncher.security.PasswordGate
import com.astrokkidd.deadlauncher.ui.components.BackArrow
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TDialog
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.terminalRow
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay


@Composable
fun AppsScreen(isActive: Boolean, onBack: () -> Unit) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val apps by app.apps.apps.collectAsStateWithLifecycle()
    val security by app.security.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<AppInfo?>(null) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    LaunchedEffect(isActive) {
        if (!isActive) {
            query = ""
            listState.scrollToItem(0)
        }
    }


    val visible = remember(apps, security.hidden, query) {
        val q = query.trim()
        apps.filter { it.packageName !in security.hidden && (q.isEmpty() || it.label.contains(q, ignoreCase = true)) }
    }

    fun submit() {
        val q = query.trim()
        if (q.isNotEmpty()) {
            visible.firstOrNull()?.let {
                AppLauncher.launch(context, it)
                query = ""
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackArrow(onBack)
            TText("~/apps $ ls | wc -l  ->  ${visible.size}", size = 16.sp, color = t.dim)
        }
        if (security.fullLock) {
            TText("> FULL LOCK ACTIVE", size = 16.sp, color = t.alert)
        }
        Spacer(Modifier.height(6.dp))
        TInput(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.focusRequester(focusRequester),
            placeholder = "SEARCH",
            prompt = "grep> ",
            imeAction = ImeAction.Go,
            onAction = ::submit,
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(visible, key = { it.component.flattenToString() }) { a ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .terminalRow(onClick = { AppLauncher.launch(context, a) }, onLongClick = { menuFor = a })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TText("> ${a.label}", size = 24.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    if (a.packageName in settings.favorites) TText(" *", color = t.dim)
                }
            }
            if (visible.isEmpty() && query.isNotBlank()) {
                item { TText("> NO MATCHES FOR '${query.trim()}'", color = t.dim) }
            }
        }
    }

    menuFor?.let { AppMenu(it, onDismiss = { menuFor = null }) }
}

@Composable
private fun AppMenu(a: AppInfo, onDismiss: () -> Unit) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val security by app.security.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val pkg = a.packageName
    val favorite = pkg in settings.favorites
    val guarded = AppGuard.isGuarded(context, pkg)
    var authFor by remember { mutableStateOf<String?>(null) }
    val removable = security.fullLock && pkg !in security.unlocked && !favorite && !AppGuard.isExempt(context, pkg)

    TDialog(onDismiss = onDismiss, title = a.label.uppercase()) {
        TText(pkg, size = 16.sp, color = t.dim, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        when {
            favorite -> TButton("REMOVE FROM FAVORITES") {
                app.settings.toggleFavorite(pkg)
                onDismiss()
            }
            // Under FULL LOCK a favorite is an unlocked app, so adding one is an admin action.
            security.fullLock && security.hasMaster -> {
                if (authFor != "favorite") {
                    TButton("ADD TO FAVORITES (ADMIN)") { authFor = "favorite" }
                } else {
                    TText("> FAVORITES BYPASS FULL LOCK. ADMIN AUTH REQUIRED.", size = 16.sp, color = t.dim)
                    PasswordGate(onSuccess = {
                        app.settings.toggleFavorite(pkg)
                        onDismiss()
                    })
                }
            }
            else -> TButton("ADD TO FAVORITES") {
                app.settings.toggleFavorite(pkg)
                onDismiss()
            }
        }
        // Removing a lock is an admin action; putting it back is free.
        when {
            removable && security.hasMaster -> if (authFor != "unlock") {
                TButton("REMOVE LOCK (ADMIN)") { authFor = "unlock" }
            } else {
                TText("> REMOVING A LOCK NEEDS ADMIN AUTH.", size = 16.sp, color = t.dim)
                PasswordGate(onSuccess = {
                    app.security.setUnlocked(pkg, true)
                    onDismiss()
                })
            }
            security.fullLock && pkg in security.unlocked && !favorite -> TButton("LOCK AGAIN") {
                app.security.setUnlocked(pkg, false)
                onDismiss()
            }
        }
        if (security.hasMaster) {
            TButton("HIDE IN VAULT") {
                app.security.setHidden(pkg, true)
                onDismiss()
            }
        } else {
            TText("> SET A MASTER PASSWORD TO HIDE APPS.", size = 16.sp, color = t.dim)
        }
        // App info has an OPEN button: a back door into a locked app.
        if (!guarded) {
            TButton("APP INFO") {
                AppLauncher.openAppInfo(context, pkg)
                onDismiss()
            }
        }
        TButton("UNINSTALL") {
            AppLauncher.uninstall(context, pkg)
            onDismiss()
        }
        TButton("CANCEL", onClick = onDismiss)
    }
}
private enum class VaultStage { PASSWORD, GAME, OPEN }

/**
 * Hidden apps: master password (skipped when already in admin mode), then the alignment
 * game. Closes itself as soon as the launcher leaves the screen.
 */
@Composable
fun VaultDialog(requirePassword: Boolean, onDismiss: () -> Unit) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val apps by app.apps.apps.collectAsStateWithLifecycle()
    val security by app.security.state.collectAsStateWithLifecycle()
    var stage by remember { mutableStateOf(if (requirePassword) VaultStage.PASSWORD else VaultStage.GAME) }
    var attempt by remember { mutableIntStateOf(0) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) onDismiss() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    TDialog(onDismiss = onDismiss, title = "HIDDEN VAULT") {
        when (stage) {
            VaultStage.PASSWORD -> {
                TText("> RESTRICTED. ADMIN AUTH REQUIRED.", color = t.dim)
                PasswordGate(onSuccess = { stage = VaultStage.GAME })
            }
            VaultStage.GAME -> {
                if (attempt > 0) TText("> ALIGNMENT FAILED. ATTEMPT #${attempt + 1}.", color = t.alert)
                key(attempt) {
                    AlignGame(
                        onWin = { stage = VaultStage.OPEN },
                        onMiss = { attempt++ },
                    )
                }
            }
            VaultStage.OPEN -> {
                val hidden = apps.filter { it.packageName in security.hidden }.distinctBy { it.packageName }
                if (hidden.isEmpty()) TText("> VAULT EMPTY.", color = t.dim)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(hidden, key = { it.packageName }) { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TText(
                                "> ${a.label}",
                                size = 22.sp,
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .terminalRow(onClick = {
                                        AppLauncher.launch(context, a, viaVault = true)
                                        onDismiss()
                                    })
                                    .padding(vertical = 6.dp),
                            )
                            TButton("UNHIDE", size = 16.sp) { app.security.setHidden(a.packageName, false) }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TButton("CLOSE", onClick = onDismiss)
    }
}