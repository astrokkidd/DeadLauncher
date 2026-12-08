package com.astrokkidd.deadlauncher.ui.screensaver

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.TerminalFont
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.min
import kotlin.random.Random

/** Star characters from far to near. */
private const val STARS = ".+*@"

/**
 * Flying through space: stars stream out from the centre, growing and brightening as they
 * approach, then reappear in the distance. Everything keeps moving, so nothing burns in.
 */
@Composable
fun AsciiStarfield() {
    val t = LocalTerminal.current
    val measurer = rememberTextMeasurer()
    val style = remember(t.fg) { TextStyle(fontFamily = TerminalFont, fontSize = 20.sp, color = t.fg) }
    val layouts = remember(style) { STARS.associateWith { measurer.measure(it.toString(), style) } }
    val field = remember { Starfield(180) }
    var frame by remember { mutableIntStateOf(0) } // bumps to redraw

    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                field.step(((now - last) / 1e9f).coerceAtMost(0.1f))
                last = now
                frame++
            }
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        frame // read, so each step redraws
        val cx = size.width / 2f
        val cy = size.height / 2f
        val scale = min(size.width, size.height) * 0.5f
        for (i in 0 until field.count) {
            val z = field.z[i]
            val sx = cx + field.x[i] / z * scale
            val sy = cy + field.y[i] / z * scale
            if (sx < 0f || sx > size.width || sy < 0f || sy > size.height) {
                field.respawn(i) // flew off the edge
                continue
            }
            val near = (1f - z).coerceIn(0f, 1f) // 0 far .. 1 close
            val glyph = STARS[(near * near * STARS.length).toInt().coerceIn(0, STARS.length - 1)]
            val layout = layouts.getValue(glyph)
            drawText(
                layout,
                color = t.fg,
                topLeft = Offset(sx - layout.size.width / 2f, sy - layout.size.height / 2f),
                alpha = (0.15f + 0.85f * near).coerceIn(0f, 1f),
            )
        }
    }
}

private class Starfield(val count: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val z = FloatArray(count)

    init {
        // Start at every depth so the screen is full straight away.
        for (i in 0 until count) respawn(i, z = 0.05f + Random.nextFloat() * 0.95f)
    }

    fun respawn(i: Int, z: Float = 1f) {
        x[i] = Random.nextFloat() * 2f - 1f
        y[i] = Random.nextFloat() * 2f - 1f
        this.z[i] = z
    }

    fun step(dt: Float) {
        for (i in 0 until count) {
            z[i] -= dt * 0.12f // slow cruise
            if (z[i] <= 0.03f) respawn(i)
        }
    }
}

private const val GLYPHS = "01ABCDEFGHJKLMNPQRSTUVWXYZ23456789\$#@%&*+=<>?/\\|"

/** Columns of characters falling at their own speeds, fading behind a bright head. */
@Composable
fun AsciiRain() {
    val t = LocalTerminal.current
    val measurer = rememberTextMeasurer()
    val style = remember(t.fg) { TextStyle(fontFamily = TerminalFont, fontSize = 18.sp, color = t.fg) }
    // One measured layout per glyph, reused every frame and recoloured when drawn.
    val layouts = remember(style) { GLYPHS.associateWith { measurer.measure(it.toString(), style) } }
    val cell = layouts.getValue('M').size

    var rain by remember { mutableIntStateOf(0) } // bumps to redraw
    val state = remember { RainState() }

    LaunchedEffect(Unit) {
        while (true) {
            state.step()
            rain++
            delay(70)
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        rain // read, so each step redraws
        val cols = (size.width / cell.width).toInt().coerceAtLeast(1)
        val rows = (size.height / cell.height).toInt() + 1
        state.resize(cols, rows)
        for (c in 0 until cols) {
            val head = state.heads[c]
            val trail = state.trails[c]
            val top = floor(head - trail).toInt()
            for (r in top..floor(head).toInt()) {
                if (r !in 0 until rows) continue
                val fade = 1f - (head - r) / trail
                val glyph = state.glyphs[r * cols + c]
                drawText(
                    layouts.getValue(glyph),
                    color = t.fg,
                    topLeft = Offset(c * cell.width.toFloat(), r * cell.height.toFloat()),
                    alpha = if (r == floor(head).toInt()) 1f else (fade * 0.8f).coerceIn(0.05f, 0.8f),
                )
            }
        }
    }
}

private class RainState {
    var cols = 0
    var rows = 0
    var heads = FloatArray(0)
    var speeds = FloatArray(0)
    var trails = FloatArray(0)
    var glyphs = CharArray(0)

    fun resize(c: Int, r: Int) {
        if (c == cols && r == rows) return
        cols = c
        rows = r
        // Start spread out above and across the screen so it fills in quickly.
        heads = FloatArray(c) { Random.nextFloat() * r * 1.5f - r * 0.5f }
        speeds = FloatArray(c) { newSpeed() }
        trails = FloatArray(c) { newTrail() }
        glyphs = CharArray(c * r) { GLYPHS.random() }
    }

    private fun newSpeed() = 0.25f + Random.nextFloat() * 0.75f // cells per step
    private fun newTrail() = 6f + Random.nextFloat() * 14f

    fun step() {
        if (cols == 0) return
        for (c in 0 until cols) {
            heads[c] += speeds[c]
            if (heads[c] - trails[c] > rows) {
                heads[c] = -Random.nextFloat() * rows * 0.5f
                speeds[c] = newSpeed()
                trails[c] = newTrail()
            }
        }
        // A few characters flicker to new ones each step.
        repeat((glyphs.size / 50).coerceAtLeast(1)) { glyphs[Random.nextInt(glyphs.size)] = GLYPHS.random() }
    }
}
