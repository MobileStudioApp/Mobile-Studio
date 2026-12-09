package com.mobilestudio.terminal

object Pty {
    init {
        System.loadLibrary("studio_native")
    }

    @JvmStatic
    external fun nativeStart(
        command: String,
        cwd: String,
        args: Array<String>,
        env: Array<String>,
        rows: Int,
        cols: Int
    ): IntArray?

    @JvmStatic
    external fun nativeResize(fd: Int, rows: Int, cols: Int)

    @JvmStatic
    external fun nativeWaitFor(pid: Int): Int

    @JvmStatic
    external fun nativeKill(pid: Int, signal: Int)
}
