package com.astrokkidd.deadlauncher.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import android.app.Activity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import com.astrokkidd.deadlauncher.ui.theme.TerminalFont
import com.astrokkidd.deadlauncher.ui.theme.TerminalStyle
import kotlinx.coroutines.delay
import kotlin.math.max

fun termStyle(
    t: TerminalStyle,
    color: Color = t.fg,
    size: TextUnit = 20.sp,
    font: FontFamily = TerminalFont,
    scaled: Boolean = true,
    glow: Boolean = true,
) = TextStyle(
    color = color,
    fontFamily = font,
    fontSize = if (scaled) size * t.scale else size,
    shadow = if (t.glow && glow && color.alpha > 0f) {
        Shadow(color = color.copy(alpha = color.alpha * 0.85f), offset = Offset.Zero, blurRadius = 14f)
    } else null,
)

/** Text in the terminal font, with optional phosphor glow. */
@Composable
fun TText(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 20.sp,
    color: Color = Color.Unspecified,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    font: FontFamily = TerminalFont,
    scaled: Boolean = true,
    glow: Boolean = true,
) {
    val t = LocalTerminal.current
    BasicText(
        text = text,
        modifier = modifier,
        style = termStyle(t, if (color == Color.Unspecified) t.fg else color, size, font, scaled, glow)
            .copy(textAlign = align),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Small dim caption above a control. */
@Composable
fun TLabel(text: String) {
    TText(text, size = 16.sp, color = LocalTerminal.current.dim, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

/** `[ LABEL ]` button that inverts while pressed. */
@Composable
fun TButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: TextUnit = 20.sp,
    onClick: () -> Unit,
) {
    val t = LocalTerminal.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val inverted = pressed && enabled
    Box(
        modifier
            .background(if (inverted) t.fg else Color.Transparent)
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        TText(
            "[ $text ]",
            size = size,
            color = when {
                !enabled -> t.faint
                inverted -> t.bg
                else -> t.fg
            },
            glow = !inverted,
        )
    }
}

/** `[X] LABEL` checkbox row. */
@Composable
fun TToggle(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val t = LocalTerminal.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TText(if (checked) "[X] " else "[ ] ", color = if (enabled) t.fg else t.faint)
        TText(label, color = if (enabled) t.fg else t.faint)
    }
}

/** Inline option picker: ` A  [B]  C `. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> TChoice(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val t = LocalTerminal.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val sel = option == selected
            TText(
                if (sel) "[${label(option)}]" else " ${label(option)} ",
                color = if (sel) t.bg else t.dim,
                glow = !sel,
                modifier = Modifier
                    .background(if (sel) t.fg else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

/** Single-line prompt-style input. */
@Composable
fun TInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    prompt: String = "> ",
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    maxLength: Int = Int.MAX_VALUE,
    size: TextUnit = 20.sp,
    onAction: () -> Unit = {},
) {
    val t = LocalTerminal.current
    BasicTextField(
        value = value,
        onValueChange = { if (it.length <= maxLength) onValueChange(it) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = termStyle(t, t.fg, size),
        cursorBrush = SolidColor(t.fg),
        visualTransformation = if (password) PasswordVisualTransformation('*') else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onDone = { onAction() },
            onGo = { onAction() },
            onSearch = { onAction() },
            onSend = { onAction() },
        ),
        decorationBox = { inner ->
            Row(
                Modifier
                    .border(1.dp, t.faint)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TText(prompt, size = size)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) TText(placeholder, size = size, color = t.faint, maxLines = 1)
                    inner()
                }
            }
        },
    )
}

/** Box with a border and a `[ TITLE ]` tab sitting on the top edge. */
@Composable
fun TPanel(
    title: String,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTerminal.current
    Box(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .border(1.dp, t.dim)
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
            content = content,
        )
        TText(
            "[ $title ]",
            size = 18.sp,
            maxLines = 1,
            modifier = Modifier
                .offset(x = 10.dp, y = (-11).dp)
                .background(t.bg)
                .then(if (onTitleClick != null) Modifier.clickable(onClick = onTitleClick) else Modifier)
                .padding(horizontal = 4.dp),
        )
    }
}

@Composable
fun TRule(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .height(1.dp)
            .background(LocalTerminal.current.faint),
    )
}

/** Clickable list row that also supports long-press. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.terminalRow(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

@Composable
fun BlinkCursor(size: TextUnit = 20.sp) {
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(530)
            on = !on
        }
    }
    TText("█", size = size, color = if (on) LocalTerminal.current.fg else Color.Transparent)
}

@Composable
fun TDialog(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val t = LocalTerminal.current
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .background(t.bg)
                .border(1.dp, t.fg)
                .padding(16.dp),
        ) {
            if (title != null) {
                TText(title, size = 26.sp, maxLines = 2)
                TRule()
            }
            content()
        }
    }
}

/** CRT scanlines + vignette drawn over everything. Doesn't take touches. */
@Composable
fun ScanlineOverlay(modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .fillMaxSize()
            .drawWithCache {
                val step = 3.dp.toPx()
                val stroke = max(1f, 1.dp.toPx() * 0.8f)
                val vignette = Brush.radialGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.55f),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = max(size.width, size.height) * 0.75f,
                )
                onDrawBehind {
                    var y = 0f
                    while (y < size.height) {
                        drawLine(Color.Black.copy(alpha = 0.28f), Offset(0f, y), Offset(size.width, y), stroke)
                        y += step
                    }
                    drawRect(vignette)
                }
            },
    )
}

/** Hides or shows the status bar for the hosting activity; re-applied on every resume. */
@Composable
fun StatusBarVisibility(hidden: Boolean) {
    val view = LocalView.current
    LifecycleResumeEffect(hidden) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (hidden) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
        onPauseOrDispose { }
    }
}

/** Back arrow for the top-left corner of a page. */
@Composable
fun BackArrow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = LocalTerminal.current.fg
    Box(
        modifier
            .clickable(onClick = onClick)
            .padding(end = 10.dp, top = 6.dp, bottom = 6.dp)
            .size(width = 30.dp, height = 24.dp),
    ) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val stroke = 3.dp.toPx()
            val midY = size.height / 2f
            val head = size.height / 2f
            drawLine(color, Offset(stroke / 2, midY), Offset(size.width, midY), stroke)
            drawLine(color, Offset(stroke / 2, midY), Offset(head, midY - head + stroke / 2), stroke)
            drawLine(color, Offset(stroke / 2, midY), Offset(head, midY + head - stroke / 2), stroke)
        }
    }
}

/**
 * Padding for the status and navigation bars that stays the same when a bar is hidden, so
 * hiding the notification bar doesn't shift the layout up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.stableSystemBarsPadding(): Modifier =
    this.windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility)