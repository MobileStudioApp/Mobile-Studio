package com.mobilestudio.python

import com.mobilestudio.core.StoragePaths
import com.mobilestudio.core.ZipUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class UpdateInfo(
    val available: Boolean,
    val remoteVersion: String?,
    val message: String,
    val url: String? = null,
    val sha256: String? = null
)

class PythonUpdater(private val runtime: PythonRuntime, private val paths: StoragePaths) {

    suspend fun check(manifestUrl: String): UpdateInfo = withContext(Dispatchers.IO) {
        if (manifestUrl.isBlank()) {
            return@withContext UpdateInfo(false, null, "No update source configured. Set a manifest URL in Settings.")
        }
        try {
            val text = httpGet(manifestUrl)
            val json = JSONObject(text)
            val version = json.getString("version")
            val remoteMinor = json.optString("minor", version.split('.').take(2).joinToString("."))
            if (remoteMinor != runtime.minor) {
                return@withContext UpdateInfo(
                    false, version,
                    "Newest runtime is Python $remoteMinor, but this app's interpreter is Python ${runtime.minor}. Update the app to move to a new minor version."
                )
            }
            val packages = json.getJSONObject("packages")
            val entry = packages.optJSONObject(runtime.abi.processAbi)
                ?: return@withContext UpdateInfo(false, version, "No runtime package published for ${runtime.abi.processAbi}")
            val installed = runtime.installedVersion()
            val newer = installed == null || compareVersions(version, installed) > 0
            UpdateInfo(
                available = newer,
                remoteVersion = version,
                message = if (newer) "Python $version is available (installed: ${installed ?: "none"})" else "Python runtime is up to date ($installed)",
                url = entry.getString("url"),
                sha256 = entry.optString("sha256").lowercase().ifEmpty { null }
            )
        } catch (e: Exception) {
            UpdateInfo(false, null, "Update check failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    suspend fun apply(info: UpdateInfo, onStep: (String) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = info.url ?: throw IOException("No download URL")
            val expected = info.sha256 ?: throw IOException("Manifest has no sha256, refusing to install an unverified runtime")
            val archive = File(paths.cache, "python-runtime-update.zip")
            onStep("Downloading Python ${info.remoteVersion}")
            val digest = download(url, archive)
            if (!digest.equals(expected, ignoreCase = true)) {
                archive.delete()
                throw IOException("Checksum mismatch, download discarded")
            }
            onStep("Unpacking")
            val staging = File(paths.pythonRoot, "runtime.update")
            staging.deleteRecursively()
            archive.inputStream().use { ZipUtil.extract(it, staging) }
            if (!File(staging, "lib/python${runtime.minor}/os.py").exists()) {
                staging.deleteRecursively()
                throw IOException("Downloaded archive does not contain a Python ${runtime.minor} standard library")
            }
            File(staging, ".version").writeText(info.remoteVersion ?: runtime.minor)
            val backup = File(paths.pythonRoot, "runtime.old")
            backup.deleteRecursively()
            if (paths.pythonRuntime.exists() && !paths.pythonRuntime.renameTo(backup)) {
                staging.deleteRecursively()
                throw IOException("Could not move the current runtime aside")
            }
            if (!staging.renameTo(paths.pythonRuntime)) {
                backup.renameTo(paths.pythonRuntime)
                throw IOException("Could not activate the new runtime")
            }
            backup.deleteRecursively()
            archive.delete()
            onStep("Installing pip")
            runtime.ensurePip()
            runtime.writeShellRc()
            runtime.refresh()
            info.remoteVersion ?: runtime.minor
        }
    }

    private fun httpGet(url: String): String {
        val connection = open(url)
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun download(url: String, target: File): String {
        target.parentFile?.mkdirs()
        val connection = open(url)
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        if (!url.startsWith("https://")) throw IOException("Only https:// update sources are allowed")
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 60000
        connection.instanceFollowRedirects = true
        return connection
    }

    private fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = (left.getOrNull(i) ?: 0) - (right.getOrNull(i) ?: 0)
            if (diff != 0) return diff
        }
        return 0
    }
}
