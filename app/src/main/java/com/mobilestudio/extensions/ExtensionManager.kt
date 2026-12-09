package com.mobilestudio.extensions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobilestudio.core.Settings
import com.mobilestudio.core.StoragePaths
import com.mobilestudio.core.ZipUtil
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream

data class ThemeInfo(val id: String, val name: String, val dark: Boolean, val colors: JSONObject)

data class CommandInfo(val title: String, val shell: String)

data class RunnerInfo(val extensions: List<String>, val command: String)

data class ExtensionInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val dir: File,
    val enabled: Boolean,
    val themes: List<ThemeInfo>,
    val snippets: JSONArray,
    val commands: List<CommandInfo>,
    val runners: List<RunnerInfo>
)

class ExtensionManager(private val paths: StoragePaths, private val settings: Settings) {
    var items by mutableStateOf<List<ExtensionInfo>>(emptyList())
        private set
    var revision by mutableIntStateOf(0)
        private set

    private val idPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")

    fun reload() {
        val root = paths.extensions
        root.mkdirs()
        val loaded = ArrayList<ExtensionInfo>()
        for (dir in root.listFiles().orEmpty().filter { it.isDirectory }) {
            parse(dir)?.let { loaded.add(it) }
        }
        items = loaded.sortedBy { it.name.lowercase() }
        revision++
    }

    private fun parse(dir: File): ExtensionInfo? {
        val manifest = File(dir, "extension.json")
        if (!manifest.isFile) return null
        return runCatching {
            val json = JSONObject(manifest.readText())
            val id = json.getString("id")
            if (!idPattern.matches(id)) return null
            val themes = ArrayList<ThemeInfo>()
            json.optJSONArray("themes")?.let { array ->
                for (i in 0 until array.length()) {
                    val t = array.getJSONObject(i)
                    themes.add(ThemeInfo(t.getString("id"), t.optString("name", t.getString("id")), t.optBoolean("dark", true), t.optJSONObject("colors") ?: JSONObject()))
                }
            }
            val commands = ArrayList<CommandInfo>()
            json.optJSONArray("commands")?.let { array ->
                for (i in 0 until array.length()) {
                    val c = array.getJSONObject(i)
                    commands.add(CommandInfo(c.getString("title"), c.getString("shell")))
                }
            }
            val runners = ArrayList<RunnerInfo>()
            json.optJSONArray("runners")?.let { array ->
                for (i in 0 until array.length()) {
                    val r = array.getJSONObject(i)
                    val exts = r.getJSONArray("extensions")
                    runners.add(RunnerInfo((0 until exts.length()).map { exts.getString(it).lowercase().removePrefix(".") }, r.getString("command")))
                }
            }
            ExtensionInfo(
                id = id,
                name = json.optString("name", id),
                version = json.optString("version", "0.0.0"),
                description = json.optString("description", ""),
                dir = dir,
                enabled = id !in settings.disabledExtensions,
                themes = themes,
                snippets = json.optJSONArray("snippets") ?: JSONArray(),
                commands = commands,
                runners = runners
            )
        }.getOrNull()
    }

    fun install(input: InputStream): Result<ExtensionInfo> = runCatching {
        val temp = File(paths.cache, "ext-" + System.currentTimeMillis())
        try {
            ZipUtil.extract(input, temp)
            val sourceRoot = when {
                File(temp, "extension.json").isFile -> temp
                else -> temp.listFiles().orEmpty().singleOrNull { it.isDirectory && File(it, "extension.json").isFile }
                    ?: throw IOException("extension.json not found in archive")
            }
            val info = parse(sourceRoot) ?: throw IOException("extension.json is invalid")
            val target = File(paths.extensions, info.id)
            target.deleteRecursively()
            sourceRoot.copyRecursively(target, overwrite = true)
            reload()
            items.first { it.id == info.id }
        } finally {
            temp.deleteRecursively()
        }
    }

    fun uninstall(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        item.dir.deleteRecursively()
        settings.updateDisabledExtensions(settings.disabledExtensions - id)
        reload()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val next = if (enabled) settings.disabledExtensions - id else settings.disabledExtensions + id
        settings.updateDisabledExtensions(next)
        reload()
    }

    private fun active(): List<ExtensionInfo> = items.filter { it.enabled }

    fun snippetsForEditor(): JSONArray {
        val out = JSONArray()
        for (ext in active()) {
            for (i in 0 until ext.snippets.length()) {
                val s = ext.snippets.optJSONObject(i) ?: continue
                out.put(
                    JSONObject()
                        .put("language", s.optString("language", "*"))
                        .put("prefix", s.optString("prefix"))
                        .put("label", s.optString("label", ext.name))
                        .put("body", s.optString("body"))
                )
            }
        }
        return out
    }

    fun themeChoices(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add("default" to "Default")
        for (ext in active()) for (t in ext.themes) out.add("${ext.id}/${t.id}" to "${t.name} (${ext.name})")
        return out
    }

    fun paletteFor(selection: String): JSONObject? {
        if (selection == "default") return null
        val (extId, themeId) = selection.split('/', limit = 2).let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        val ext = active().firstOrNull { it.id == extId } ?: return null
        return ext.themes.firstOrNull { it.id == themeId }?.colors
    }

    fun themeIsDark(selection: String): Boolean? {
        if (selection == "default") return null
        val (extId, themeId) = selection.split('/', limit = 2).let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        return active().firstOrNull { it.id == extId }?.themes?.firstOrNull { it.id == themeId }?.dark
    }

    fun commands(): List<Pair<ExtensionInfo, CommandInfo>> = active().flatMap { ext -> ext.commands.map { ext to it } }

    fun runnerFor(file: File): String? {
        val extension = file.extension.lowercase()
        for (ext in active()) for (runner in ext.runners) {
            if (extension in runner.extensions) return runner.command
        }
        return null
    }
}
