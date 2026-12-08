package com.astrokkidd.deadlauncher.ui.screensaver

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.astrokkidd.deadlauncher.data.LauncherSettings
import com.astrokkidd.deadlauncher.data.SaverStyle
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/** Lets SYS show the screensaver on demand. */
object ScreenSaverControl {
    var previewRequests by mutableIntStateOf(0)
        private set

    fun preview() {
        previewRequests++
    }
}

/** The phone's own screen-off timeout, in ms. */
fun screenTimeoutMs(context: Context): Long =
    runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT).toLong() }
        .getOrDefault(60_000L)

/** Inactivity before the saver starts: a fixed delay, or half the screen timeout. */
fun screensaverDelayMs(context: Context, settings: LauncherSettings): Long =
    if (settings.screensaverDelay > 0) settings.screensaverDelay * 1000L
    else (screenTimeoutMs(context) / 2).coerceAtLeast(5_000L)

/**
 * Wraps the launcher: notices touches (without taking them), and after [screensaverDelayMs] of
 * none shows the bouncing logo on top. Only runs while the launcher is on screen; never while
 * the keyboard is up, so typing doesn't trigger it.
 */
@Composable
fun ScreenSaverHost(
    settings: LauncherSettings,
    imeVisible: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var resumed by remember { mutableStateOf(true) }
    var active by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        resumed = true
        lastTouch = System.currentTimeMillis()
        onPauseOrDispose {
            resumed = false
            active = false // the screen went off or another app opened
        }
    }

    // Idle countdown, restarted by every touch.
    LaunchedEffect(lastTouch, resumed, settings.screensaver, settings.screensaverDelay, imeVisible) {
        if (!settings.screensaver || !resumed || imeVisible || active) return@LaunchedEffect
        val wait = screensaverDelayMs(context, settings) - (System.currentTimeMillis() - lastTouch)
        if (wait > 0) delay(wait)
        active = true
    }

    // Drop keyboard focus when it starts, so no text cursor or handle floats above it.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(active) { if (active) focusManager.clearFocus(force = true) }

    // PREVIEW from SYS.
    val preview = ScreenSaverControl.previewRequests
    LaunchedEffect(preview) { if (preview > 0) active = true }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        // Initial pass: see every touch first, but leave it for the UI underneath.
                        awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch = System.currentTimeMillis()
                    }
                }
            },
    ) {
        content()
        if (active) {
            SaverOverlay(
                hideStatusBar = settings.hideStatusBar,
                onWake = {
                    active = false
                    lastTouch = System.currentTimeMillis()
                },
            ) {
                when (settings.screensaverStyle) {
                    SaverStyle.LOGO -> BouncingLogo(settings.use24h)
                    SaverStyle.STARS -> AsciiStarfield()
                    SaverStyle.RAIN -> AsciiRain()
                }
            }
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * What every screensaver shares: full screen in the theme's background colour, bars hidden, and
 * any tap wakes (and is swallowed, so it doesn't also press whatever is underneath).
 */
@Composable
private fun SaverOverlay(hideStatusBar: Boolean, onWake: () -> Unit, content: @Composable () -> Unit) {
    val t = LocalTerminal.current
    val view = LocalView.current
    val wake by rememberUpdatedState(onWake)

    DisposableEffect(Unit) {
        val window = view.context.activity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.navigationBars())
            if (!hideStatusBar) controller?.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(t.bg)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        e.changes.forEach { it.consume() }
                        if (e.type == PointerEventType.Release) wake()
                    }
                }
            },
    ) {
        content()
    }
}

/** DEAD//OS drifting round the screen in the theme's colours, bouncing off the edges. */
@Composable
private fun BouncingLogo(use24h: Boolean) {
    val t = LocalTerminal.current
    val density = LocalDensity.current

    var screen by remember { mutableStateOf(IntSize.Zero) }
    var logo by remember { mutableStateOf(IntSize.Zero) }
    var x by remember { mutableFloatStateOf(-1f) }
    var y by remember { mutableFloatStateOf(-1f) }
    var now by remember { mutableStateOf(LocalTime.now()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(1000)
        }
    }

    LaunchedEffect(screen, logo) {
        if (screen == IntSize.Zero || logo == IntSize.Zero) return@LaunchedEffect
        val maxX = (screen.width - logo.width).coerceAtLeast(0).toFloat()
        val maxY = (screen.height - logo.height).coerceAtLeast(0).toFloat()
        if (x < 0) {
            x = Random.nextFloat() * maxX
            y = Random.nextFloat() * maxY
        }
        // Slow and steady: easy on the eyes, and keeps an OLED from burning in.
        val speed = with(density) { 35.dp.toPx() }
        var vx = if (Random.nextBoolean()) speed else -speed
        var vy = if (Random.nextBoolean()) speed * 0.8f else -speed * 0.8f
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { frame ->
                val dt = ((frame - last) / 1e9f).coerceAtMost(0.1f)
                last = frame
                var nx = x + vx * dt
                var ny = y + vy * dt
                if (nx <= 0f || nx >= maxX) {
                    vx = -vx
                    nx = nx.coerceIn(0f, maxX)
                }
                if (ny <= 0f || ny >= maxY) {
                    vy = -vy
                    ny = ny.coerceIn(0f, maxY)
                }
                x = nx
                y = ny
            }
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { screen = it }) {
        Column(
            Modifier
                .offset { IntOffset(x.coerceAtLeast(0f).toInt(), y.coerceAtLeast(0f).toInt()) }
                .onSizeChanged { logo = it },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TText("DEAD//OS", size = 60.sp, color = t.fg, scaled = false, maxLines = 1)
            TText(
                now.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a")).uppercase() + "  ::  IDLE",
                size = 20.sp,
                color = t.dim,
                scaled = false,
                maxLines = 1,
            )
        }
    }
}
