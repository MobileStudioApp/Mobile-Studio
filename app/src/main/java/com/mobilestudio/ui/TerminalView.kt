package com.mobilestudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilestudio.StudioViewModel
import com.mobilestudio.terminal.Cell
import com.mobilestudio.terminal.TerminalEmulator
import com.mobilestudio.terminal.TerminalTab

private val TerminalBgDark = Color(0xFF14161B)
private val TerminalBgLight = Color(0xFFFAFAFA)

@Composable
fun TerminalPanel(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val c = LocalStudio.current
    val background = if (c.dark) TerminalBgDark else TerminalBgLight
    Column(modifier.background(background)) {
        Row(
            Modifier.fillMaxWidth().height(34.dp).background(c.panel).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("TERMINAL", color = c.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp))
            vm.terminals.forEachIndexed { index, tab ->
                val active = index == vm.activeTerminal
                Row(
                    Modifier
                        .background(if (active) c.panel2 else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { vm.activeTerminal = index }
                        .padding(start = 10.dp, end = 4.dp)
                        .height(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tab.title + if (tab.exitCode != null) " (ended)" else "", color = if (active) c.fg else c.muted, fontSize = 12.sp)
                    IconButton(onClick = { vm.closeTerminal(index) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, "Close terminal", tint = c.muted, modifier = Modifier.size(13.dp))
                    }
                }
            }
            IconButton(onClick = { vm.newTerminal() }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Add, "New terminal", tint = c.muted, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = { vm.terminalOpen = false }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, "Hide terminal", tint = c.muted, modifier = Modifier.size(20.dp))
            }
        }
        val tab = vm.terminals.getOrNull(vm.activeTerminal)
        if (tab == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                ActionChip("Start a terminal", { vm.newTerminal() })
            }
        } else {
            TerminalSurface(tab, background, Modifier.weight(1f))
            TerminalInput(vm, tab)
        }
    }
}

@Composable
private fun TerminalSurface(tab: TerminalTab, background: Color, modifier: Modifier) {
    val c = LocalStudio.current
    val emulator = tab.emulator
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = remember(c.dark) {
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, color = if (c.dark) Color(0xFFD7DCE5) else Color(0xFF24292F))
    }
    val glyph = remember(style) { measurer.measure("M", style).size }
    val padding = 6.dp
    val listState = rememberLazyListState()
    val version = emulator.version
    val count = emulator.lines.size
    LaunchedEffect(version) {
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
        val wasAtBottom = info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        if (wasAtBottom && count > 0) listState.scrollToItem(count - 1)
    }
    val defaultFg = style.color
    val cursorColor = c.accent
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = padding),
        modifier = modifier.fillMaxWidth().onSizeChanged { size ->
            val padPx = with(density) { padding.toPx() } * 2
            val cols = ((size.width - padPx) / glyph.width.toFloat()).toInt()
            val rows = (size.height / glyph.height.toFloat()).toInt()
            tab.resize(cols, rows)
        }
    ) {
        items(count) { index ->
            val annotated = remember(version, index, tab.exitCode) {
                val cursorCol = if (index == emulator.cursorRow && tab.exitCode == null) emulator.cursorCol else -1
                renderLine(emulator.lines.getOrNull(index).orEmpty(), cursorCol, defaultFg, background, cursorColor)
            }
            Text(annotated, style = style, softWrap = false, maxLines = 1)
        }
    }
}

private fun renderLine(cells: List<Cell>, cursorCol: Int, defaultFg: Color, defaultBg: Color, cursorColor: Color): AnnotatedString {
    var last = cells.size
    while (last > 0 && cells[last - 1].ch == ' ' && cells[last - 1].bg == 0 && !cells[last - 1].inverse) last--
    val length = maxOf(last, cursorCol + 1)
    return buildAnnotatedString {
        if (length == 0) append(" ")
        for (i in 0 until length) {
            val cell = cells.getOrNull(i) ?: Cell()
            var foreground = if (cell.fg == 0) defaultFg else Color(cell.fg)
            var background = if (cell.bg == 0) Color.Unspecified else Color(cell.bg)
            if (cell.inverse) {
                val swappedFg = if (background == Color.Unspecified) defaultBg else background
                background = foreground
                foreground = swappedFg
            }
            if (i == cursorCol) {
                background = cursorColor
                foreground = defaultBg
            }
            pushStyle(
                SpanStyle(
                    color = foreground,
                    background = background,
                    fontWeight = if (cell.bold) FontWeight.Bold else null,
                    textDecoration = if (cell.underline) TextDecoration.Underline else null
                )
            )
            append(cell.ch)
            pop()
        }
    }
}

@Composable
private fun TerminalInput(vm: StudioViewModel, tab: TerminalTab) {
    val c = LocalStudio.current
    var text by remember(tab.id) { mutableStateOf("") }
    var ctrl by remember(tab.id) { mutableStateOf(false) }
    val ended = tab.exitCode != null

    Row(
        Modifier.fillMaxWidth().background(c.panel).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        KeyButton("ESC") { tab.send("\u001b") }
        KeyButton("TAB") { tab.send("\t") }
        KeyButton("CTRL", highlighted = ctrl) { ctrl = !ctrl }
        KeyButton("↑") { tab.send("\u001b[A") }
        KeyButton("↓") { tab.send("\u001b[B") }
        KeyButton("←") { tab.send("\u001b[D") }
        KeyButton("→") { tab.send("\u001b[C") }
        KeyButton("^C") { tab.send("\u0003") }
        KeyButton("^D") { tab.send("\u0004") }
        KeyButton("|") { text += "|" }
        KeyButton("/") { text += "/" }
        KeyButton("-") { text += "-" }
        KeyButton("~") { text += "~" }
    }
    Row(
        Modifier.fillMaxWidth().background(c.panel).padding(start = 10.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("$", color = Color(0xFF8BD49C), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = text,
            onValueChange = { value ->
                if (ctrl && value.length > text.length) {
                    val typed = value.last()
                    if (typed.isLetter()) tab.send(((typed.uppercaseChar().code) and 0x1f).toChar().toString())
                    ctrl = false
                } else {
                    text = value
                }
            },
            enabled = !ended,
            singleLine = true,
            modifier = Modifier.weight(1f).onFocusChanged { vm.terminalFocused = it.isFocused },
            textStyle = TextStyle(color = c.fg, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onAny = {
                tab.send(text + "\r")
                text = ""
            })
        )
        if (ended) {
            ActionChip("Restart", { vm.newTerminal() })
        } else {
            IconButton(onClick = {
                tab.send(text + "\r")
                text = ""
            }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = c.accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun KeyButton(label: String, highlighted: Boolean = false, onClick: () -> Unit) {
    val c = LocalStudio.current
    Box(
        Modifier
            .background(if (highlighted) c.accent.copy(alpha = 0.3f) else c.panel2, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (highlighted) c.accent else c.fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}
