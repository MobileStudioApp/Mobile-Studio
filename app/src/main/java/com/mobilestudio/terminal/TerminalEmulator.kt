package com.mobilestudio.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

data class Cell(
    val ch: Char = ' ',
    val fg: Int = 0,
    val bg: Int = 0,
    val bold: Boolean = false,
    val underline: Boolean = false,
    val inverse: Boolean = false
)

class TerminalEmulator(var cols: Int = 80, var rows: Int = 24) {
    val lines = ArrayList<ArrayList<Cell>>()
    var cursorRow = 0
        private set
    var cursorCol = 0
        private set
    var version by mutableIntStateOf(0)
        private set

    private var pen = Cell()
    private var savedRow = 0
    private var savedCol = 0
    private var state = GROUND
    private val csi = StringBuilder()
    private val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var carry = ByteArray(0)

    init {
        lines.add(ArrayList())
    }

    fun resize(newCols: Int, newRows: Int) {
        if (newCols > 0) cols = newCols
        if (newRows > 0) rows = newRows
    }

    fun feed(bytes: ByteArray) {
        val data = if (carry.isEmpty()) bytes else carry + bytes
        val input = ByteBuffer.wrap(data)
        val chars = CharBuffer.allocate(data.size + 1)
        decoder.reset()
        decoder.decode(input, chars, false)
        carry = if (input.hasRemaining()) data.copyOfRange(input.position(), data.size) else ByteArray(0)
        chars.flip()
        while (chars.hasRemaining()) process(chars.get())
        version++
    }

    fun feedText(text: String) = feed(text.toByteArray(Charsets.UTF_8))

    private fun screenTop(): Int = maxOf(0, lines.size - rows)

    private fun ensureRow(row: Int) {
        while (lines.size <= row) lines.add(ArrayList())
    }

    private fun lineFeed() {
        cursorRow++
        ensureRow(cursorRow)
        while (lines.size > MAX_LINES) {
            lines.removeAt(0)
            cursorRow--
            savedRow = maxOf(0, savedRow - 1)
        }
    }

    private fun put(c: Char) {
        if (cursorCol >= cols) {
            cursorCol = 0
            lineFeed()
        }
        val line = lines[cursorRow]
        while (line.size < cursorCol) line.add(Cell())
        val cell = pen.copy(ch = c)
        if (cursorCol < line.size) line[cursorCol] = cell else line.add(cell)
        cursorCol++
    }

    private fun process(c: Char) {
        when (state) {
            GROUND -> when {
                c == '\u001b' -> state = ESC
                c == '\n' -> lineFeed()
                c == '\r' -> cursorCol = 0
                c == '\b' -> cursorCol = maxOf(0, cursorCol - 1)
                c == '\t' -> cursorCol = minOf(cols - 1, (cursorCol / 8 + 1) * 8)
                c < ' ' || c == '\u007f' -> {}
                else -> put(c)
            }
            ESC -> {
                state = GROUND
                when (c) {
                    '[' -> {
                        csi.setLength(0)
                        state = CSI
                    }
                    ']' -> state = OSC
                    '(', ')', '*', '+', '#' -> state = SKIP_ONE
                    '7' -> {
                        savedRow = cursorRow
                        savedCol = cursorCol
                    }
                    '8' -> {
                        cursorRow = savedRow.coerceIn(0, lines.size - 1)
                        cursorCol = savedCol
                    }
                    'M' -> if (cursorRow > screenTop()) cursorRow--
                    'c' -> reset()
                }
            }
            CSI -> {
                if (c.code in 0x20..0x3F) {
                    csi.append(c)
                } else {
                    state = GROUND
                    executeCsi(c)
                }
            }
            OSC -> when (c) {
                '\u0007' -> state = GROUND
                '\u001b' -> state = OSC_ESC
            }
            OSC_ESC -> state = GROUND
            SKIP_ONE -> state = GROUND
        }
    }

    private fun reset() {
        lines.clear()
        lines.add(ArrayList())
        cursorRow = 0
        cursorCol = 0
        pen = Cell()
    }

    private fun executeCsi(command: Char) {
        val raw = csi.toString()
        val privateMode = raw.startsWith("?") || raw.startsWith(">") || raw.startsWith("=")
        val body = if (privateMode) raw.substring(1) else raw
        val params = if (body.isEmpty()) emptyList() else body.split(';').map { it.filter(Char::isDigit).toIntOrNull() ?: -1 }
        fun p(index: Int, default: Int): Int {
            val v = params.getOrNull(index) ?: return default
            return if (v < 0) default else v
        }
        if (privateMode) return

        when (command) {
            'A' -> cursorRow = maxOf(screenTop(), cursorRow - maxOf(1, p(0, 1)))
            'B' -> {
                cursorRow = minOf(screenTop() + rows - 1, cursorRow + maxOf(1, p(0, 1)))
                ensureRow(cursorRow)
            }
            'C' -> cursorCol = minOf(cols - 1, cursorCol + maxOf(1, p(0, 1)))
            'D' -> cursorCol = maxOf(0, cursorCol - maxOf(1, p(0, 1)))
            'E' -> {
                cursorRow = minOf(screenTop() + rows - 1, cursorRow + maxOf(1, p(0, 1)))
                ensureRow(cursorRow)
                cursorCol = 0
            }
            'F' -> {
                cursorRow = maxOf(screenTop(), cursorRow - maxOf(1, p(0, 1)))
                cursorCol = 0
            }
            'G' -> cursorCol = (maxOf(1, p(0, 1)) - 1).coerceIn(0, cols - 1)
            'H', 'f' -> {
                val row = screenTop() + (maxOf(1, p(0, 1)) - 1).coerceIn(0, rows - 1)
                ensureRow(row)
                cursorRow = row
                cursorCol = (maxOf(1, p(1, 1)) - 1).coerceIn(0, cols - 1)
            }
            'd' -> {
                val row = screenTop() + (maxOf(1, p(0, 1)) - 1).coerceIn(0, rows - 1)
                ensureRow(row)
                cursorRow = row
            }
            'J' -> eraseDisplay(p(0, 0))
            'K' -> eraseLine(p(0, 0))
            'P' -> {
                val line = lines[cursorRow]
                val count = maxOf(1, p(0, 1))
                if (cursorCol < line.size) {
                    val end = minOf(line.size, cursorCol + count)
                    line.subList(cursorCol, end).clear()
                }
            }
            '@' -> {
                val line = lines[cursorRow]
                while (line.size < cursorCol) line.add(Cell())
                repeat(maxOf(1, p(0, 1))) { line.add(cursorCol, Cell()) }
            }
            'X' -> {
                val line = lines[cursorRow]
                val count = maxOf(1, p(0, 1))
                for (i in cursorCol until minOf(line.size, cursorCol + count)) line[i] = Cell()
            }
            'L' -> repeat(maxOf(1, p(0, 1))) { lines.add(cursorRow, ArrayList()) }
            'M' -> repeat(maxOf(1, p(0, 1))) { if (cursorRow < lines.size) lines.removeAt(cursorRow) }
            's' -> {
                savedRow = cursorRow
                savedCol = cursorCol
            }
            'u' -> {
                cursorRow = savedRow.coerceIn(0, lines.size - 1)
                cursorCol = savedCol
            }
            'm' -> applySgr(if (params.isEmpty()) listOf(0) else params)
        }
        if (lines.isEmpty()) lines.add(ArrayList())
        cursorRow = cursorRow.coerceIn(0, lines.size - 1)
    }

    private fun eraseLine(mode: Int) {
        val line = lines[cursorRow]
        when (mode) {
            0 -> if (cursorCol < line.size) line.subList(cursorCol, line.size).clear()
            1 -> for (i in 0..minOf(cursorCol, line.size - 1)) line[i] = Cell()
            else -> line.clear()
        }
    }

    private fun eraseDisplay(mode: Int) {
        when (mode) {
            0 -> {
                eraseLine(0)
                for (r in cursorRow + 1 until lines.size) lines[r].clear()
            }
            1 -> {
                for (r in screenTop() until cursorRow) lines[r].clear()
                eraseLine(1)
            }
            2 -> for (r in screenTop() until lines.size) lines[r].clear()
            3 -> {
                val top = screenTop()
                for (r in top until lines.size) lines[r].clear()
                if (top > 0) {
                    repeat(top) { lines.removeAt(0) }
                    cursorRow = maxOf(0, cursorRow - top)
                }
            }
        }
    }

    private fun applySgr(params: List<Int>) {
        var i = 0
        while (i < params.size) {
            val code = if (params[i] < 0) 0 else params[i]
            when {
                code == 0 -> pen = Cell()
                code == 1 -> pen = pen.copy(bold = true)
                code == 4 -> pen = pen.copy(underline = true)
                code == 7 -> pen = pen.copy(inverse = true)
                code == 22 -> pen = pen.copy(bold = false)
                code == 24 -> pen = pen.copy(underline = false)
                code == 27 -> pen = pen.copy(inverse = false)
                code in 30..37 -> pen = pen.copy(fg = palette(code - 30))
                code == 39 -> pen = pen.copy(fg = 0)
                code in 40..47 -> pen = pen.copy(bg = palette(code - 40))
                code == 49 -> pen = pen.copy(bg = 0)
                code in 90..97 -> pen = pen.copy(fg = palette(code - 90 + 8))
                code in 100..107 -> pen = pen.copy(bg = palette(code - 100 + 8))
                code == 38 || code == 48 -> {
                    val mode = params.getOrNull(i + 1) ?: -1
                    var color = 0
                    if (mode == 5) {
                        color = palette((params.getOrNull(i + 2) ?: 0).coerceIn(0, 255))
                        i += 2
                    } else if (mode == 2) {
                        val r = (params.getOrNull(i + 2) ?: 0).coerceIn(0, 255)
                        val g = (params.getOrNull(i + 3) ?: 0).coerceIn(0, 255)
                        val b = (params.getOrNull(i + 4) ?: 0).coerceIn(0, 255)
                        color = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        i += 4
                    }
                    pen = if (code == 38) pen.copy(fg = color) else pen.copy(bg = color)
                }
            }
            i++
        }
    }

    companion object {
        private const val GROUND = 0
        private const val ESC = 1
        private const val CSI = 2
        private const val OSC = 3
        private const val OSC_ESC = 4
        private const val SKIP_ONE = 5
        const val MAX_LINES = 3000

        private val base16 = intArrayOf(
            0xFF1E2127.toInt(), 0xFFE06C75.toInt(), 0xFF98C379.toInt(), 0xFFE5C07B.toInt(),
            0xFF61AFEF.toInt(), 0xFFC678DD.toInt(), 0xFF56B6C2.toInt(), 0xFFABB2BF.toInt(),
            0xFF5C6370.toInt(), 0xFFFF7B86.toInt(), 0xFFB5E890.toInt(), 0xFFF0D08A.toInt(),
            0xFF7DC4FF.toInt(), 0xFFD88DF0.toInt(), 0xFF73D0DB.toInt(), 0xFFFFFFFF.toInt()
        )

        fun palette(index: Int): Int {
            if (index < 16) return base16[index]
            if (index < 232) {
                val n = index - 16
                val steps = intArrayOf(0, 95, 135, 175, 215, 255)
                val r = steps[n / 36]
                val g = steps[(n / 6) % 6]
                val b = steps[n % 6]
                return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            val level = 8 + (index - 232) * 10
            return (0xFF shl 24) or (level shl 16) or (level shl 8) or level
        }
    }
}
