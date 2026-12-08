package com.astrokkidd.deadlauncher.ui.home

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay

/** Wall-clock millis, refreshed every [periodMs] while the launcher is visible. */
@Composable
internal fun rememberTicker(periodMs: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, periodMs) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(periodMs - now % periodMs)
            }
        }
    }
    return now
}

/** `[██████░░░░]` progress bar. */
internal fun bar(fraction: Float, cells: Int = 20): String {
    val filled = (fraction.coerceIn(0f, 1f) * cells).toInt()
    return "[" + "█".repeat(filled) + "░".repeat(cells - filled) + "]"
}

private data class Power(val level: Int, val charging: Boolean, val source: String, val tempC: Float?)

private fun readPower(context: Context): Power? {
    val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    if (level < 0 || scale <= 0) return null
    val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val source = when (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "WIRELESS"
        else -> "BATTERY"
    }
    val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    return Power(
        level = level * 100 / scale,
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
        source = source,
        tempC = if (temp == Int.MIN_VALUE) null else temp / 10f,
    )
}

@Composable
fun BatteryPanel() {
    val context = LocalContext.current
    val t = LocalTerminal.current
    val now = rememberTicker(30_000)
    val power = remember(now) { readPower(context) }

    TPanel("POWER") {
        if (power == null) {
            TText("> NO BATTERY DATA", color = t.dim)
            return@TPanel
        }
        val low = power.level <= 15 && !power.charging
        Row(verticalAlignment = Alignment.Bottom) {
            SegmentText(power.level.toString().padStart(3, '!'), 40.sp)
            Spacer(Modifier.width(6.dp))
            TText("%", size = 26.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                TText(
                    when {
                        power.charging && power.level >= 100 -> "FULL"
                        power.charging -> "CHARGING"
                        low -> "LOW POWER"
                        else -> "DISCHARGING"
                    },
                    color = if (low) t.alert else t.fg,
                )
                TText(
                    "SRC ${power.source}" + (power.tempC?.let { "  %.0f°C".format(it) } ?: ""),
                    size = 16.sp,
                    color = t.dim,
                )
            }
        }
        TText(bar(power.level / 100f), size = 16.sp, color = if (low) t.alert else t.dim, maxLines = 1)
    }
}
