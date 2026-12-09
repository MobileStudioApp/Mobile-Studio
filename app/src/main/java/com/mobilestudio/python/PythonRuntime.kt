package com.mobilestudio.python

import android.content.Context
import com.mobilestudio.BuildConfig
import com.mobilestudio.core.StoragePaths
import com.mobilestudio.core.ZipUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface PythonState {
    data object Checking : PythonState
    data class Unsupported(val reason: String) : PythonState
    data class NotBundled(val reason: String) : PythonState
    data object NeedsSetup : PythonState
    data class Installing(val step: String) : PythonState
    data class Ready(val version: String) : PythonState
    data class Failed(val message: String) : PythonState
}

data class ProcessOutcome(val exitCode: Int, val output: String)

class PythonRuntime(private val context: Context, private val paths: StoragePaths) {
    private val mutableState = MutableStateFlow<PythonState>(PythonState.Checking)
    val state: StateFlow<PythonState> = mutableState.asStateFlow()

    val minor: String = BuildConfig.PYTHON_VERSION
    val abi: AbiInfo = DeviceAbi.detect(context)

    private val nativeDir: File get() = File(context.applicationInfo.nativeLibraryDir)
    val executable: File get() = File(nativeDir, "libpythonbin.so")
    private val sharedLibrary: File get() = File(nativeDir, "libpython$minor.so")
    private val versionFile: File get() = File(paths.pythonRuntime, ".version")
    private val stdlibMarker: File get() = File(paths.pythonRuntime, "lib/python$minor/os.py")

    fun installedVersion(): String? = runCatching { versionFile.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun bundledVersion(): String? = runCatching {
        context.assets.open("python/VERSION").bufferedReader().use { it.readText().trim() }
    }.getOrNull()

    private fun bundledStdlibAsset(): String = "python/stdlib-${abi.processAbi}.zip"

    private fun hasBundledStdlib(): Boolean = runCatching { context.assets.open(bundledStdlibAsset()).close(); true }.getOrDefault(false)

    private fun isInstalled(): Boolean = stdlibMarker.exists() && versionFile.exists()

    private fun hasPip(): Boolean = File(paths.pythonRuntime, "lib/python$minor/site-packages/pip").isDirectory

    suspend fun refresh(): PythonState = withContext(Dispatchers.IO) {
        val next: PythonState = when {
            !abi.pythonSupported -> PythonState.Unsupported(
                "Official Python for Android is built for arm64-v8a and x86_64. This app is running as ${abi.processAbi}, so the editor and shell work but Python does not."
            )
            !sharedLibrary.exists() || !executable.exists() -> PythonState.NotBundled(
                "The Python interpreter was not packaged into this build. Run tools/prepare_python.sh and rebuild."
            )
            isInstalled() -> PythonState.Ready(installedVersion() ?: minor)
            else -> PythonState.NeedsSetup
        }
        mutableState.value = next
        next
    }

    suspend fun install(): Boolean = withContext(Dispatchers.IO) {
        val current = refresh()
        if (current is PythonState.Unsupported || current is PythonState.NotBundled) return@withContext false
        try {
            if (!isInstalled()) {
                if (!hasBundledStdlib()) {
                    throw IOException("Standard library archive ${bundledStdlibAsset()} is missing from the app")
                }
                mutableState.value = PythonState.Installing("Unpacking standard library")
                val staging = File(paths.pythonRoot, "runtime.staging")
                staging.deleteRecursively()
                context.assets.open(bundledStdlibAsset()).use { ZipUtil.extract(it, staging) }
                paths.pythonRuntime.deleteRecursively()
                if (!staging.renameTo(paths.pythonRuntime)) throw IOException("Could not activate the runtime directory")
                versionFile.writeText(bundledVersion() ?: minor)
            }
            ensurePip()
            writeShellRc()
            refresh()
            true
        } catch (e: Exception) {
            mutableState.value = PythonState.Failed(e.message ?: e.javaClass.simpleName)
            false
        }
    }

    suspend fun ensurePip() {
        if (hasPip()) return
        mutableState.value = PythonState.Installing("Installing pip")
        val outcome = run(listOf("-m", "ensurepip", "--default-pip"), includePipTarget = false)
        if (outcome.exitCode != 0 && !hasPip()) {
            throw IOException("ensurepip failed: ${outcome.output.takeLast(400)}")
        }
    }

    fun environment(includePipTarget: Boolean = true): Map<String, String> {
        val env = LinkedHashMap<String, String>()
        env["HOME"] = paths.home.absolutePath
        env["TMPDIR"] = paths.cache.absolutePath
        env["LANG"] = "en_US.UTF-8"
        env["PYTHONHOME"] = paths.pythonRuntime.absolutePath
        env["PYTHONPATH"] = paths.sitePackages.absolutePath
        env["PYTHONIOENCODING"] = "utf-8"
        env["PYTHONDONTWRITEBYTECODE"] = "1"
        env["LD_LIBRARY_PATH"] = nativeDir.absolutePath
        env["SSL_CERT_DIR"] = "/system/etc/security/cacerts"
        env["PIP_CACHE_DIR"] = File(paths.pythonPip, "cache").absolutePath
        env["PIP_DISABLE_PIP_VERSION_CHECK"] = "1"
        env["PIP_NO_INPUT"] = "1"
        if (includePipTarget) env["PIP_TARGET"] = paths.sitePackages.absolutePath
        env["PY_EXE"] = executable.absolutePath
        env["PATH"] = "${paths.pythonBin.absolutePath}:/system/bin:/system/xbin"
        env["ENV"] = File(paths.pythonBin, "shrc").absolutePath
        env["TERM"] = "xterm-256color"
        env["COLORTERM"] = "truecolor"
        return env
    }

    fun writeShellRc() {
        paths.pythonBin.mkdirs()
        val ready = isInstalled()
        val lines = ArrayList<String>()
        lines.add("PS1='\\w \\$ '")
        lines.add("alias ll='ls -la'")
        if (ready) {
            lines.add("python() { \"\$PY_EXE\" \"\$@\"; }")
            lines.add("python3() { \"\$PY_EXE\" \"\$@\"; }")
            lines.add("pip() { \"\$PY_EXE\" -m pip \"\$@\"; }")
            lines.add("pip3() { \"\$PY_EXE\" -m pip \"\$@\"; }")
        } else {
            val message = "echo 'Python is not set up. Open the Python panel and choose Set up Python.'; return 1"
            for (name in listOf("python", "python3", "pip", "pip3")) lines.add("$name() { $message; }")
        }
        File(paths.pythonBin, "shrc").writeText(lines.joinToString("\n") + "\n")
    }

    suspend fun run(
        args: List<String>,
        includePipTarget: Boolean = true,
        workingDir: File = paths.home,
        mergeStderr: Boolean = true,
        onLine: ((String) -> Unit)? = null
    ): ProcessOutcome = withContext(Dispatchers.IO) {
        if (!executable.exists()) return@withContext ProcessOutcome(127, "Python interpreter is not available")
        paths.sitePackages.mkdirs()
        val builder = ProcessBuilder(listOf(executable.absolutePath) + args)
        builder.environment().clear()
        builder.environment().putAll(environment(includePipTarget))
        builder.directory(workingDir)
        builder.redirectErrorStream(mergeStderr)
        val process = try {
            builder.start()
        } catch (e: IOException) {
            return@withContext ProcessOutcome(126, e.message ?: "Could not start Python")
        }
        process.outputStream.close()
        val collected = StringBuilder()
        process.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                collected.appendLine(line)
                onLine?.invoke(line)
            }
        }
        ProcessOutcome(process.waitFor(), collected.toString())
    }
}
