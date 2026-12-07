package com.astrokkidd.deadlauncher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.astrokkidd.deadlauncher.R

/** Text colour presets for SYS > DISPLAY (also offered for the secondary colour). */
enum class TermColor(val label: String, val argb: Long) {
    GREEN("PHOSPHOR", 0xFF33FF66),
    AMBER("AMBER", 0xFFFFB000),
    CYAN("CYAN", 0xFF2CF2FF),
    WHITE("MONO", 0xFFE6E6E6),
    RED("RED ALERT", 0xFFFF3B3B),
    MAGENTA("SYNTH", 0xFFFF4FD8),
    BLUE("COBALT", 0xFF5AA9FF),
}

/** Background presets. */
enum class BgColor(val label: String, val argb: Long) {
    VOID("VOID", 0xFF000000),
    GRAPHITE("GRAPHITE", 0xFF15171A),
    NAVY("NAVY", 0xFF06102A),
    FOREST("FOREST", 0xFF04170A),
    SEPIA("SEPIA", 0xFF1C1307),
    PLUM("PLUM", 0xFF190A1D),
    PAPER("PAPER", 0xFFE9E3CF),
}
enum class TextScale(val label: String, val factor: Float) {
    SMALL("S", 0.85f),
    MEDIUM("M", 1f),
    LARGE("L", 1.2f),
}

@Immutable
data class TerminalStyle(
    val fg: Color,
    val dim: Color,
    val faint: Color,
    val bg: Color,
    val alert: Color,
    val glow: Boolean,
    val scale: Float,
)

/**
 * @param secondary labels, captions and borders; null derives a dimmed [fg].
 * @param background null derives a near-black tinted toward [fg].
 */
fun terminalStyle(
    fg: Color = Color(TermColor.GREEN.argb),
    secondary: Color? = null,
    background: Color? = null,
    glow: Boolean = false,
    scale: Float = 1f,
): TerminalStyle {
    val second = secondary ?: fg.copy(alpha = 0.6f)
    val redText = fg.red > 0.75f && fg.green < 0.5f && fg.blue < 0.5f
    return TerminalStyle(
        fg = fg,
        dim = second,
        faint = (secondary ?: fg).copy(alpha = if (secondary != null) 0.4f else 0.22f),
        bg = background ?: lerp(Color.Black, fg, 0.04f),
        alert = if (redText) Color(0xFFFFD23F) else Color(0xFFFF4545),
        glow = glow,
        scale = scale,
    )
}
/** VT323 — a VT320 terminal face. */
val TerminalFont = FontFamily(Font(R.font.vt323))

/** DSEG7 — seven-segment LCD digits for the clock. */
val DigitalFont = FontFamily(Font(R.font.dseg7))

val LocalTerminal = staticCompositionLocalOf { terminalStyle() }

@Composable
fun TerminalTheme(style: TerminalStyle, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = style.fg,
        onPrimary = style.bg,
        background = style.bg,
        onBackground = style.fg,
        surface = style.bg,
        onSurface = style.fg,
    )
    CompositionLocalProvider(LocalTerminal provides style) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
