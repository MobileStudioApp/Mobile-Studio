package com.mobilestudio.terminal

import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.concurrent.thread

data class ShellSpec(
    val command: String,
    val args: List<String>,
    val cwd: File,
    val env: Map<String, String>
)

class PtySession(
    private val spec: ShellSpec,
    private var rows: Int,
    private var cols: Int,
    private val onData: (ByteArray) -> Unit,
    private val onExit: (Int) -> Unit
) {
    private var pid = -1
    private var descriptor: ParcelFileDescriptor? = null
    private var output: FileOutputStream? = null
    private val writer = Executors.newSingleThreadExecutor()

    @Volatile
    var alive = false
        private set

    fun start(): Boolean {
        val argv = (listOf(spec.command) + spec.args).toTypedArray()
        val envp = spec.env.map { "${it.key}=${it.value}" }.toTypedArray()
        val result = try {
            Pty.nativeStart(spec.command, spec.cwd.absolutePath, argv, envp, rows, cols)
        } catch (e: UnsatisfiedLinkError) {
            null
        } ?: return false
        pid = result[0]
        val pfd = ParcelFileDescriptor.adoptFd(result[1])
        descriptor = pfd
        output = FileOutputStream(pfd.fileDescriptor)
        alive = true
        thread(name = "pty-reader", isDaemon = true) {
            val input = FileInputStream(pfd.fileDescriptor)
            val buffer = ByteArray(8192)
            try {
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) onData(buffer.copyOf(count))
                }
            } catch (_: IOException) {
            }
            val code = Pty.nativeWaitFor(pid)
            alive = false
            onExit(code)
        }
        return true
    }

    fun write(bytes: ByteArray) {
        if (!alive) return
        writer.execute {
            try {
                output?.write(bytes)
                output?.flush()
            } catch (_: IOException) {
            }
        }
    }

    fun write(text: String) = write(text.toByteArray(Charsets.UTF_8))

    fun resize(newRows: Int, newCols: Int) {
        if (newRows <= 0 || newCols <= 0) return
        if (newRows == rows && newCols == cols) return
        rows = newRows
        cols = newCols
        val pfd = descriptor ?: return
        if (alive) Pty.nativeResize(pfd.fd, rows, cols)
    }

    fun interrupt() {
        write(byteArrayOf(3))
    }

    fun close() {
        if (alive && pid > 0) Pty.nativeKill(pid, 9)
        writer.shutdown()
        try {
            descriptor?.close()
        } catch (_: IOException) {
        }
    }
}
