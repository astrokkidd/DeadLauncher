package com.astrokkidd.deadlauncher.security

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import com.astrokkidd.deadlauncher.ui.components.stableSystemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TRule
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay

private enum class Stage { LOCKOUT, COOLDOWN, PHRASE, PASSWORD, GAME }

private val QUIPS = listOf(
    "IS THIS REALLY WORTH IT?",
    "THE OUTSIDE WORLD IS STILL RUNNING.",
    "NOTHING IMPORTANT HAPPENED IN THERE.",
    "YOUR FUTURE SELF IS WATCHING.",
    "STILL TIME TO PRESS ABORT.",
    "CONSIDER: A GLASS OF WATER INSTEAD.",
    "THIS DELAY IS FOR YOUR OWN GOOD.",
    "WHAT WERE YOU DOING BEFORE THIS?",
)

/**
 * Gate pipeline: LOCKOUT (after repeated wrong passwords) → COOLDOWN (forced wait) →
 * PHRASE (type a confession) → PASSWORD (hidden apps only) → GAME (three alignment waves).
 * A wrong password or a missed alignment sends you back to the very start, cooldown included.
 */
@Composable
fun LockScreen(
    label: String,
    needPassword: Boolean,
    onSuccess: () -> Unit,
    onAbort: () -> Unit,
) {
    val security = LauncherApp.instance.security
    val cfg by security.state.collectAsStateWithLifecycle()
    val t = LocalTerminal.current

    // Each friction part can be switched off; a null stage means "open the app".
    fun afterPassword(): Stage? = if (cfg.requireGame) Stage.GAME else null
    fun afterPhrase(): Stage? = if (needPassword) Stage.PASSWORD else afterPassword()
    fun afterCooldown(): Stage? = if (cfg.requirePhrase) Stage.PHRASE else afterPhrase()
    fun afterLockout(): Stage? = if (cfg.waitEnabled && cfg.delaySeconds > 0) Stage.COOLDOWN else afterCooldown()
    fun initial(): Stage? =
        if (needPassword && security.lockoutRemainingMs() > 0) Stage.LOCKOUT else afterLockout()

    var stage by remember { mutableStateOf<Stage?>(initial()) }
    var round by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(stage) { if (stage == null) onSuccess() }

    fun restart(why: String) {
        message = why
        round++
        stage = initial()
    }

    Column(
        Modifier
            .fillMaxSize()
            .stableSystemBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TText("DEAD//OS SECURITY KERNEL", size = 16.sp, color = t.dim)
        TText("ACCESS CONTROL :: ${label.uppercase()}", size = 26.sp, align = TextAlign.Center, maxLines = 2)
        TRule()
        message?.let { TText(it, color = t.alert, align = TextAlign.Center) }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            key(round, stage) {
                when (stage) {
                    Stage.LOCKOUT -> LockoutStage { stage = afterLockout() }
                    Stage.COOLDOWN -> CooldownStage(cfg.delaySeconds) { stage = afterCooldown() }
                    Stage.PHRASE -> PhraseStage(label) { stage = afterPhrase() }
                    Stage.PASSWORD -> PasswordStage { pw ->
                        when {
                            security.lockoutRemainingMs() > 0 -> {
                                round++
                                stage = Stage.LOCKOUT
                            }
                            security.verifyMaster(pw) -> {
                                security.recordSuccess()
                                message = null
                                stage = afterPassword()
                            }
                            else -> {
                                security.recordFailure()
                                restart("ACCESS DENIED :: FAILURE #${security.state.value.failedAttempts}")
                            }
                        }
                    }
                    Stage.GAME -> AlignGame(
                        onWin = { stage = null },
                        onMiss = { restart("ALIGNMENT FAILED :: SEQUENCE RESET") },
                    )
                    null -> TText("ACCESS GRANTED", size = 32.sp)
                }
            }
        }

        TButton("ABORT", onClick = onAbort)
    }
}
@Composable
private fun LockoutStage(onDone: () -> Unit) {
    val t = LocalTerminal.current
    val remaining = rememberLockoutRemaining()
    LaunchedEffect(remaining == 0L) { if (remaining == 0L) onDone() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TText("SYSTEM LOCKOUT", size = 34.sp, color = t.alert)
        TText("TOO MANY FAILED ATTEMPTS", color = t.dim)
        Spacer(Modifier.height(16.dp))
        TText(formatDuration(remaining), size = 44.sp, color = t.alert)
        Spacer(Modifier.height(16.dp))
        TText("EACH LOCKOUT IS LONGER THAN THE LAST.", size = 16.sp, color = t.dim, align = TextAlign.Center)
    }
}

@Composable
private fun CooldownStage(seconds: Int, onDone: () -> Unit) {
    val t = LocalTerminal.current
    var remaining by remember { mutableIntStateOf(seconds) }
    val quipOffset = remember { QUIPS.indices.random() }
    LaunchedEffect(Unit) {
        while (remaining > 0) {
            delay(1000)
            remaining--
        }
        onDone()
    }
    val width = 20
    val filled = ((seconds - remaining) * width) / seconds.coerceAtLeast(1)
    val quip = QUIPS[(quipOffset + (seconds - remaining) / 4) % QUIPS.size]

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TText("ESTABLISHING SECURE CHANNEL", color = t.dim)
        Spacer(Modifier.height(12.dp))
        TText("[" + "#".repeat(filled) + "-".repeat(width - filled) + "]", size = 24.sp)
        Spacer(Modifier.height(12.dp))
        TText("T-MINUS %02d".format(remaining), size = 40.sp)
        Spacer(Modifier.height(20.dp))
        TText("> $quip", color = t.dim, align = TextAlign.Center)
    }
}

@Composable
private fun PhraseStage(label: String, onDone: () -> Unit) {
    val t = LocalTerminal.current
    val target = "I CHOOSE TO OPEN ${label.uppercase()}"
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    fun check() {
        if (input.trim() == target) onDone()
        else {
            error = true
            input = ""
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TText("TYPE THE FOLLOWING EXACTLY:", color = t.dim)
        Spacer(Modifier.height(8.dp))
        TText(target, size = 24.sp, align = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TInput(
            value = input,
            onValueChange = { input = it },
            placeholder = "CONFESSION",
            imeAction = ImeAction.Done,
            keyboardType = KeyboardType.Text,
            onAction = ::check,
        )
        TButton("SUBMIT", onClick = ::check)
        if (error) TText("MISMATCH. CASE MATTERS.", color = t.alert)
    }
}

@Composable
private fun PasswordStage(onSubmit: (String) -> Unit) {
    val t = LocalTerminal.current
    var password by remember { mutableStateOf("") }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TText("HIDDEN APP :: MASTER PASSWORD REQUIRED", color = t.dim, align = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TInput(
            value = password,
            onValueChange = { password = it },
            placeholder = "MASTER PASSWORD",
            password = true,
            keyboardType = KeyboardType.Password,
            onAction = { if (password.isNotEmpty()) onSubmit(password) },
        )
        TButton("AUTHENTICATE") { if (password.isNotEmpty()) onSubmit(password) }
    }
}
