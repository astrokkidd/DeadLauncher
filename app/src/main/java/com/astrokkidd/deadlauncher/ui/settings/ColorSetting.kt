package com.astrokkidd.deadlauncher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astrokkidd.deadlauncher.ui.components.TButton
import com.astrokkidd.deadlauncher.ui.components.TChoice
import com.astrokkidd.deadlauncher.ui.components.TDialog
import com.astrokkidd.deadlauncher.ui.components.TInput
import com.astrokkidd.deadlauncher.ui.components.TLabel
import com.astrokkidd.deadlauncher.ui.components.TPanel
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.TerminalStyle

private const val CUSTOM = "CUSTOM"

fun hexOf(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)

/**
 * One colour slot: preset chips, an optional automatic choice, and CUSTOM, which opens an
 * RGB/hex editor.
 *
 * @param value the stored colour, or null for [autoLabel]
 * @param effective the colour currently shown, used to seed the editor
 * @param preview the theme with a candidate colour put in this slot, for the editor's preview
 */
@Composable
fun ColorSetting(
    title: String,
    value: Long?,
    effective: Color,
    presets: List<Pair<String, Long>>,
    autoLabel: String? = null,
    preview: (Color) -> TerminalStyle,
    onChange: (Long?) -> Unit,
) {
    val t = LocalTerminal.current
    var editing by remember { mutableStateOf(false) }
    val options = listOfNotNull(autoLabel) + presets.map { it.first } + CUSTOM
    val selected = when (value) {
        null -> autoLabel ?: CUSTOM
        else -> presets.firstOrNull { it.second == value }?.first ?: CUSTOM
    }

    Row(Modifier.padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        TText(title, size = 16.sp, color = t.dim)
        Spacer(Modifier.width(8.dp))
        Swatch(effective, Modifier.size(width = 22.dp, height = 14.dp))
        Spacer(Modifier.width(6.dp))
        TText(if (value == null) "AUTO" else hexOf(value), size = 16.sp, color = t.dim)
    }
    TChoice(options, selected, { it }) { choice ->
        when (choice) {
            CUSTOM -> editing = true
            autoLabel -> onChange(null)
            else -> onChange(presets.first { it.first == choice }.second)
        }
    }

    if (editing) {
        ColorEditor(
            title = title,
            initial = value ?: (effective.toArgbLong()),
            preview = preview,
            onDismiss = { editing = false },
            onApply = {
                onChange(it)
                editing = false
            },
        )
    }
}

@Composable
private fun ColorEditor(
    title: String,
    initial: Long,
    preview: (Color) -> TerminalStyle,
    onDismiss: () -> Unit,
    onApply: (Long) -> Unit,
) {
    var rgb by remember { mutableLongStateOf(initial and 0xFFFFFF) }
    var hex by remember { mutableStateOf("%06X".format(rgb)) }
    fun setRgb(v: Long) {
        rgb = v and 0xFFFFFF
        hex = "%06X".format(rgb)
    }
    val argb = 0xFF000000 or rgb

    TDialog(onDismiss = onDismiss, title = "CUSTOM :: $title") {
        // Preview: the whole theme with the candidate colour in this slot.
        val p = preview(Color(argb))
        CompositionLocalProvider(LocalTerminal provides p) {
            Column(Modifier.fillMaxWidth().background(p.bg).padding(horizontal = 8.dp, vertical = 4.dp)) {
                TPanel("PREVIEW") {
                    TText("user@dead:~$ ls")
                    TText("> SECONDARY TEXT", color = p.dim)
                    TText("> WARNING", color = p.alert)
                }
            }
        }

        TLabel("HEX")
        TInput(
            value = hex,
            onValueChange = { raw ->
                hex = raw.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                if (hex.length == 6) rgb = hex.toLong(16)
            },
            prompt = "# ",
            keyboardType = KeyboardType.Ascii,
            maxLength = 7,
        )
        Spacer(Modifier.height(6.dp))
        listOf(Triple("R", 16, Color(0xFFFF4040)), Triple("G", 8, Color(0xFF40FF60)), Triple("B", 0, Color(0xFF4A8CFF))).forEach { (name, shift, tint) ->
            val channel = ((rgb shr shift) and 0xFF).toInt()
            ChannelBar(name, channel, tint) { v -> setRgb((rgb and (0xFFL shl shift).inv()) or (v.toLong() shl shift)) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TButton("APPLY") { onApply(argb) }
            TButton("CANCEL", onClick = onDismiss)
        }
    }
}

/** `R [-] ████████░░░░ [+] 128`: tap or drag the bar; the buttons nudge by 1. */
@Composable
private fun ChannelBar(name: String, value: Int, tint: Color, onChange: (Int) -> Unit) {
    val t = LocalTerminal.current
    val set by rememberUpdatedState(onChange)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        TText(name, size = 22.sp)
        TButton("-", size = 18.sp) { set((value - 1).coerceAtLeast(0)) }
        Box(
            Modifier
                .weight(1f)
                .height(26.dp)
                .border(1.dp, t.dim)
                .padding(3.dp)
                .pointerInput(Unit) {
                    fun at(x: Float) = set((x / size.width * 255f).toInt().coerceIn(0, 255))
                    detectTapGestures { at(it.x) }
                }
                .pointerInput(Unit) {
                    fun at(x: Float) = set((x / size.width * 255f).toInt().coerceIn(0, 255))
                    detectHorizontalDragGestures { change, _ -> at(change.position.x) }
                },
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(value / 255f).background(tint))
        }
        TButton("+", size = 18.sp) { set((value + 1).coerceAtMost(255)) }
        TText("%3d".format(value), size = 20.sp, modifier = Modifier.width(40.dp))
    }
}

@Composable
private fun Swatch(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.border(1.dp, LocalTerminal.current.dim).padding(2.dp).background(color))
}

private fun Color.toArgbLong(): Long {
    val c = copy(alpha = 1f)
    val r = (c.red * 255 + 0.5f).toLong()
    val g = (c.green * 255 + 0.5f).toLong()
    val b = (c.blue * 255 + 0.5f).toLong()
    return 0xFF000000 or (r shl 16) or (g shl 8) or b
}
