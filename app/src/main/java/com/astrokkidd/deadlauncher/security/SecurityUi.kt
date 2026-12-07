package com.astrokkidd.deadlauncher.security

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay

/** Milliseconds of lockout left; ticks down live. */
@Composable
fun rememberLockoutRemaining(): Long {
    val sec by LauncherApp.instance.security.state.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sec.lockoutUntil) {
        now = System.currentTimeMillis()
        while (now < sec.lockoutUntil) {
            delay(250)
            now = System.currentTimeMillis()
        }
    }
    return (sec.lockoutUntil - now).coerceAtLeast(0L)
}

fun formatDuration(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Master-password prompt shared by the security settings and the hidden vault. */
@Composable
fun PasswordGate(onSuccess: () -> Unit) {
    val security = LauncherApp.instance.security
    val t = LocalTerminal.current
    val remaining = rememberLockoutRemaining()
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (password.isEmpty() || security.lockoutRemainingMs() > 0) return
        if (security.verifyMaster(password)) {
            security.recordSuccess()
            onSuccess()
        } else {
            security.recordFailure()
            message = "ACCESS DENIED :: FAILURE #${security.state.value.failedAttempts}"
        }
        password = ""
    }

    Column {
        if (remaining > 0) {
            TText("> SYSTEM LOCKOUT :: RETRY IN ${formatDuration(remaining)}", color = t.alert)
        } else {
            TInput(
                value = password,
                onValueChange = { password = it },
                placeholder = "MASTER PASSWORD",
                password = true,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
                onAction = ::submit,
            )
            Spacer(Modifier.height(4.dp))
            TButton("AUTHENTICATE", onClick = ::submit)
        }
        message?.let { TText(it, color = t.alert) }
    }
}
