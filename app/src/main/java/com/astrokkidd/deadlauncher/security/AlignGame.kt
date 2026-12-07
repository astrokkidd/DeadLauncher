package com.astrokkidd.deadlauncher.security

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min
import kotlin.random.Random

/** The ring turns in detents of this many degrees; the goal always sits on one. */
private const val SNAP = 5f

/** Allowed misalignment per wave, in degrees either side (whole detents). Each wave is stricter. */
private val TOLERANCE = listOf(10f, 5f, 0f)

private fun snap(a: Float): Float = ((Math.round(a / SNAP) * SNAP) % 360f + 360f) % 360f

private enum class Phase { PLAYING, ALIGNED, MISSED, DONE }

/** Signed smallest difference between two angles, in -180..180. */
private fun angleDiff(a: Float, b: Float): Float = ((a - b) % 360f + 540f) % 360f - 180f

/** Pointer angle around [c], in degrees clockwise from 12 o'clock. */
private fun angleAt(p: Offset, c: Offset): Float =
    Math.toDegrees(atan2((p.x - c.x).toDouble(), (c.y - p.y).toDouble())).toFloat()

/** A fresh (ring, target) pair at least 90° apart, so every wave needs a real turn. */
private fun newWave(): Pair<Float, Float> {
    val ring = snap(Random.nextFloat() * 360f)
    val target = snap(ring + 90f + Random.nextFloat() * 180f)
    return ring to target
}

/**
 * Three waves of turning a ring by hand: drag the ring until the dash on it lines up with
 * the fixed dash outside it, then SUBMIT. Each wave starts from a new position with a
 * tighter window. One bad submit and [onMiss] is called (callers start over).
 */
@Composable
fun AlignGame(onWin: () -> Unit, onMiss: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTerminal.current
    val haptics = LocalHapticFeedback.current
    val win by rememberUpdatedState(onWin)
    val miss by rememberUpdatedState(onMiss)

    val first = remember { newWave() }
    var wave by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(Phase.PLAYING) }
    // [raw] follows the finger; [ring] is that angle snapped to the nearest detent.
    var raw by remember { mutableFloatStateOf(first.first) }
    val ring = snap(raw)
    var target by remember { mutableFloatStateOf(first.second) }

    LaunchedEffect(phase) {
        when (phase) {
            Phase.ALIGNED -> {
                delay(600)
                val (r, tg) = newWave()
                raw = r
                target = tg
                wave++
                phase = Phase.PLAYING
            }
            Phase.DONE -> {
                delay(500)
                win()
            }
            Phase.MISSED -> {
                delay(700)
                miss()
            }
            Phase.PLAYING -> Unit
        }
    }

    fun submit() {
        if (phase != Phase.PLAYING) return
        if (abs(angleDiff(ring, target)) <= TOLERANCE[wave] + 0.01f) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            phase = if (wave == TOLERANCE.lastIndex) Phase.DONE else Phase.ALIGNED
        } else {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            phase = Phase.MISSED
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TText("WAVE ${min(wave + 1, TOLERANCE.size)}/${TOLERANCE.size}", size = 26.sp)
            TOLERANCE.indices.forEach { i ->
                val cleared = i < wave || phase == Phase.DONE || (i == wave && phase == Phase.ALIGNED)
                TText(if (cleared) "[#]" else "[ ]", size = 22.sp, color = if (cleared) t.fg else t.dim)
            }
        }
        TText(
            when (phase) {
                Phase.PLAYING -> "TURN THE RING. LINE UP THE DASHES."
                Phase.ALIGNED -> "ALIGNED."
                Phase.MISSED -> "MISALIGNED."
                Phase.DONE -> "LOCK DISENGAGED."
            },
            color = if (phase == Phase.MISSED) t.alert else t.dim,
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))

        val fg = t.fg
        val alert = t.alert
        Canvas(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .aspectRatio(1f)
                .pointerInput(Unit) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    var last = 0f
                    detectDragGestures(
                        onDragStart = { last = angleAt(it, c) },
                        onDrag = { change, _ ->
                            change.consume()
                            if (phase != Phase.PLAYING) return@detectDragGestures
                            // Ignore drags through the very centre, where the angle is meaningless.
                            if ((change.position - c).getDistance() < size.width * 0.08f) return@detectDragGestures
                            val now = angleAt(change.position, c)
                            val before = snap(raw)
                            raw = (raw + angleDiff(now, last) + 360f) % 360f
                            last = now
                            if (snap(raw) != before) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    )
                },
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f * 0.66f
            val stroke = 3.dp.toPx()
            val color = if (phase == Phase.MISSED) alert else fg

            // The goal outside the ring: a wide bracket spanning every accepted detent.
            val tol = TOLERANCE[min(wave, TOLERANCE.lastIndex)]
            val span = 2 * tol + SNAP // half a detent of margin each side
            val goalR = r + 24.dp.toPx()
            drawArc(
                color = fg,
                startAngle = target - 90f - span / 2f,
                sweepAngle = span,
                useCenter = false,
                topLeft = Offset(c.x - goalR, c.y - goalR),
                size = Size(goalR * 2, goalR * 2),
                style = Stroke(14.dp.toPx()),
            )
            // The ring and the dash on it.
            drawCircle(color, r, c, style = Stroke(stroke))
            rotate(ring, c) {
                drawLine(color, Offset(c.x, c.y - r - 9.dp.toPx()), Offset(c.x, c.y - r + 9.dp.toPx()), stroke)
            }
        }

        Spacer(Modifier.height(8.dp))
        TButton("SUBMIT", enabled = phase == Phase.PLAYING, onClick = ::submit)
    }
}
