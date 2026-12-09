package com.mobilestudio.python

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.InputStream

data class PipPackage(val name: String, val version: String)

class PipManager(private val runtime: PythonRuntime, private val cacheDir: () -> File) {

    suspend fun list(): List<PipPackage> {
        val outcome = runtime.run(
            listOf("-m", "pip", "list", "--format=json", "--disable-pip-version-check"),
            mergeStderr = false
        )
        if (outcome.exitCode != 0) return emptyList()
        val start = outcome.output.indexOf('[')
        if (start < 0) return emptyList()
        return runCatching {
            val array = JSONArray(outcome.output.substring(start))
            (0 until array.length()).map {
                val item = array.getJSONObject(it)
                PipPackage(item.getString("name"), item.getString("version"))
            }.sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    suspend fun install(spec: String, onLine: (String) -> Unit): Int {
        val parts = splitSpec(spec)
        if (parts.isEmpty()) return 2
        return runtime.run(listOf("-m", "pip", "install") + parts, onLine = onLine).exitCode
    }

    suspend fun upgrade(name: String, onLine: (String) -> Unit): Int {
        return runtime.run(listOf("-m", "pip", "install", "--upgrade", name), onLine = onLine).exitCode
    }

    suspend fun uninstall(name: String, onLine: (String) -> Unit): Int {
        return runtime.run(listOf("-m", "pip", "uninstall", "-y", name), onLine = onLine).exitCode
    }

    suspend fun show(name: String): String {
        return runtime.run(listOf("-m", "pip", "show", name)).output
    }

    suspend fun freeze(): String {
        return runtime.run(listOf("-m", "pip", "freeze"), mergeStderr = false).output
    }

    suspend fun installWheel(fileName: String, input: InputStream, onLine: (String) -> Unit): Int {
        val verdict = WheelValidator.validate(fileName, runtime.minor, runtime.abi)
        if (!verdict.compatible) {
            onLine("Rejected $fileName")
            onLine(verdict.reason)
            return 3
        }
        onLine("Compatible: ${verdict.reason}")
        val staged = withContext(Dispatchers.IO) {
            val dir = File(cacheDir(), "wheels").also { it.mkdirs() }
            val target = File(dir, fileName)
            input.use { source -> target.outputStream().use { source.copyTo(it) } }
            target
        }
        return try {
            runtime.run(listOf("-m", "pip", "install", staged.absolutePath), onLine = onLine).exitCode
        } finally {
            staged.delete()
        }
    }

    private fun splitSpec(spec: String): List<String> {
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var quote: Char? = null
        for (c in spec.trim()) {
            when {
                quote != null -> if (c == quote) quote = null else current.append(c)
                c == '"' || c == '\'' -> quote = c
                c.isWhitespace() -> if (current.isNotEmpty()) {
                    parts.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(c)
            }
        }
        if (current.isNotEmpty()) parts.add(current.toString())
        return parts
    }
}
