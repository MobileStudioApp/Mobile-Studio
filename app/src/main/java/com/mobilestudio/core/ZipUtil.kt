package com.mobilestudio.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

object ZipUtil {
    fun extract(input: InputStream, destination: File, onEntry: ((String) -> Unit)? = null) {
        destination.mkdirs()
        val root = destination.canonicalFile
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val target = File(root, entry.name).canonicalFile
                if (target.path != root.path && !target.path.startsWith(root.path + File.separator)) {
                    throw IOException("Blocked unsafe archive entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { out -> zip.copyTo(out) }
                    onEntry?.invoke(entry.name)
                }
                zip.closeEntry()
            }
        }
    }
}
