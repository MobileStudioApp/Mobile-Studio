package com.mobilestudio.core

import android.content.Context
import java.io.File

class StoragePaths(private val context: Context) {
    val externalFiles: File
        get() = (context.getExternalFilesDir(null) ?: File(context.filesDir, "external")).also { it.mkdirs() }

    @Suppress("DEPRECATION")
    val mediaRoot: File
        get() = (context.externalMediaDirs.firstOrNull() ?: File(context.filesDir, "media")).also { it.mkdirs() }

    val projects: File get() = File(mediaRoot, "Projects")
    val exports: File get() = File(mediaRoot, "Exports")
    val extensions: File get() = File(externalFiles, "extensions")
    val config: File get() = File(externalFiles, "config")
    val cache: File get() = File(externalFiles, "cache")

    val pythonRoot: File get() = File(context.filesDir, "Python")
    val pythonRuntime: File get() = File(pythonRoot, "runtime")
    val pythonBin: File get() = File(pythonRoot, "bin")
    val pythonPip: File get() = File(pythonRoot, "pip")
    val sitePackages: File get() = File(pythonRoot, "site-packages")

    val home: File get() = File(context.filesDir, "home")

    fun ensure() {
        listOf(
            projects, exports, extensions, config, cache,
            pythonRoot, pythonBin, pythonPip, sitePackages, home
        ).forEach { it.mkdirs() }
    }
}
