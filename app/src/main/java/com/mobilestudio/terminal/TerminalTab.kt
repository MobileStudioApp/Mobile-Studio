package com.mobilestudio.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class TerminalTab(val id: Int, val title: String) {
    val emulator = TerminalEmulator(80, 24)
    var session: PtySession? = null
    var exitCode by mutableStateOf<Int?>(null)

    fun send(text: String) {
        session?.write(text)
    }

    fun resize(cols: Int, rows: Int) {
        if (cols < 10 || rows < 2) return
        emulator.resize(cols, rows)
        session?.resize(rows, cols)
    }

    fun close() {
        session?.close()
        session = null
    }
}
