package com.mobilestudio

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilestudio.core.FileOps
import com.mobilestudio.core.Settings
import com.mobilestudio.core.StoragePaths
import com.mobilestudio.editor.EditorController
import com.mobilestudio.editor.EditorEvents
import com.mobilestudio.extensions.CommandInfo
import com.mobilestudio.extensions.ExtensionInfo
import com.mobilestudio.extensions.ExtensionManager
import com.mobilestudio.python.PipManager
import com.mobilestudio.python.PipPackage
import com.mobilestudio.python.PythonRuntime
import com.mobilestudio.python.PythonState
import com.mobilestudio.python.PythonUpdater
import com.mobilestudio.python.UpdateInfo
import com.mobilestudio.terminal.PtySession
import com.mobilestudio.terminal.ShellSpec
import com.mobilestudio.terminal.TerminalTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class Panel { Explorer, Search, Extensions, Python, Settings }

data class TabState(val id: String, val file: File, val dirty: Boolean = false)

sealed interface DialogState {
    data class Input(
        val title: String,
        val initial: String,
        val hint: String,
        val confirm: String,
        val onSubmit: (String) -> Unit
    ) : DialogState

    data class Confirm(
        val title: String,
        val message: String,
        val confirm: String,
        val secondary: String?,
        val onConfirm: () -> Unit,
        val onSecondary: (() -> Unit)?
    ) : DialogState
}

class StudioViewModel(application: Application) : AndroidViewModel(application), EditorEvents {
    val paths = StoragePaths(application).also { it.ensure() }
    val settings = Settings(application)
    val python = PythonRuntime(application, paths)
    val pip = PipManager(python) { paths.cache }
    val extensions = ExtensionManager(paths, settings)
    private val updater = PythonUpdater(python, paths)

    var editor: EditorController? = null
    var editorReady by mutableStateOf(false)
        private set

    var projectRoot by mutableStateOf<File?>(null)
        private set
    val expanded = mutableStateListOf<String>()
    var tree by mutableStateOf<List<FileOps.Node>>(emptyList())
        private set
    val projects = mutableStateListOf<File>()

    val tabs = mutableStateListOf<TabState>()
    var activeId by mutableStateOf<String?>(null)
        private set

    var status by mutableStateOf("Ready")
    var panel by mutableStateOf(Panel.Explorer)
    var sidebarOpen by mutableStateOf(true)
    var terminalOpen by mutableStateOf(false)
    var cursorText by mutableStateOf("Ln 1, Col 1")
    var dialog by mutableStateOf<DialogState?>(null)

    val terminals = mutableStateListOf<TerminalTab>()
    var activeTerminal by mutableIntStateOf(0)
    private var terminalCounter = 0

    var searchQuery by mutableStateOf("")
    var searchCase by mutableStateOf(false)
    var searchRegex by mutableStateOf(false)
    var searching by mutableStateOf(false)
        private set
    var searchMessage by mutableStateOf("")
        private set
    val searchResults = mutableStateListOf<FileOps.SearchHit>()
    private var searchJob: Job? = null

    val pythonState = python.state
    val pythonLog = mutableStateListOf<String>()
    var pythonBusy by mutableStateOf(false)
        private set
    val packages = mutableStateListOf<PipPackage>()
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
        private set

    val activeTab: TabState? get() = tabs.firstOrNull { it.id == activeId }

    init {
        extensions.reload()
        refreshProjects()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { python.refresh() }
            withContext(Dispatchers.IO) { python.writeShellRc() }
            if (python.state.value is PythonState.Ready) refreshPackages()
        }
        val last = settings.lastProject
        if (last.isNotEmpty()) {
            File(last).takeIf { it.isDirectory && FileOps.isInside(paths.projects, it) }?.let { openProject(it) }
        }
    }

    var terminalFocused by mutableStateOf(false)

    fun attachEditor(controller: EditorController) {
        editor = controller
        editorReady = false
    }

    fun detachEditor(controller: EditorController) {
        if (editor === controller) {
            editor = null
            editorReady = false
        }
    }

    override fun onEditorReady() {
        editorReady = true
        if (tabs.isNotEmpty()) restoreTabs()
    }

    private fun restoreTabs() {
        val snapshot = tabs.toList()
        val current = activeId
        viewModelScope.launch {
            for (tab in snapshot) {
                val text = withContext(Dispatchers.IO) { runCatching { tab.file.readText() }.getOrNull() } ?: continue
                editor?.openDoc(tab.id, text, FileOps.languageFor(tab.file))
            }
            snapshot.indices.forEach { onDirtyChanged(snapshot[it].id, false) }
            if (current != null) editor?.activate(current)
        }
    }

    override fun onDirtyChanged(id: String, dirty: Boolean) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index >= 0 && tabs[index].dirty != dirty) tabs[index] = tabs[index].copy(dirty = dirty)
    }

    override fun onCursorChanged(id: String, line: Int, column: Int, selected: Int) {
        if (id != activeId) return
        cursorText = if (selected > 0) "Ln $line, Col $column ($selected selected)" else "Ln $line, Col $column"
    }

    override fun onSaveShortcut() {
        saveActive()
    }

    fun effectiveDark(systemDark: Boolean): Boolean =
        extensions.themeIsDark(settings.editorTheme) ?: uiDark(systemDark)

    fun uiDark(systemDark: Boolean): Boolean = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    fun pushEditorConfig(systemDark: Boolean) {
        editor?.setConfig(
            effectiveDark(systemDark),
            settings.fontSize,
            settings.wordWrap,
            settings.tabSize,
            extensions.paletteFor(settings.editorTheme),
            extensions.snippetsForEditor()
        )
    }

    fun refreshProjects() {
        val list = FileOps.children(paths.projects).filter { it.isDirectory }
        projects.clear()
        projects.addAll(list)
    }

    fun openProject(dir: File) {
        projectRoot = dir
        settings.updateLastProject(dir.absolutePath)
        expanded.clear()
        panel = Panel.Explorer
        refreshTree()
        status = "Opened project ${dir.name}"
    }

    fun closeProject() {
        projectRoot = null
        settings.updateLastProject("")
        tree = emptyList()
        refreshProjects()
    }

    fun promptNewProject() {
        dialog = DialogState.Input("New project", "", "Project name", "Create") { name ->
            val result = FileOps.createFolder(paths.projects, name)
            result.onSuccess { dir ->
                File(dir, "main.py").writeText("def main():\n    print(\"Hello from Mobile Studio\")\n\n\nif __name__ == \"__main__\":\n    main()\n")
                File(dir, "README.md").writeText("# ${dir.name}\n")
                refreshProjects()
                openProject(dir)
                openFile(File(dir, "main.py"))
            }.onFailure { status = it.message ?: "Could not create project" }
        }
    }

    fun refreshTree() {
        val root = projectRoot
        if (root == null) {
            tree = emptyList()
            return
        }
        val open = expanded.toSet()
        viewModelScope.launch {
            tree = withContext(Dispatchers.IO) { FileOps.flatten(root, open) }
        }
    }

    fun toggleFolder(dir: File) {
        val key = dir.absolutePath
        if (!expanded.remove(key)) expanded.add(key)
        refreshTree()
    }

    fun openFile(file: File, line: Int? = null, column: Int = 1) {
        val id = file.absolutePath
        if (tabs.any { it.id == id }) {
            activateTab(id)
            if (line != null) editor?.gotoLine(line, column)
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    require(file.isFile) { "Not a file" }
                    require(file.length() <= FileOps.MAX_OPEN_BYTES) { "File is larger than 2 MB" }
                    require(FileOps.looksLikeText(file)) { "Binary files cannot be opened" }
                    file.readText()
                }
            }
            val text = result.getOrElse {
                status = it.message ?: "Could not open file"
                return@launch
            }
            if (tabs.any { it.id == id }) {
                activateTab(id)
                return@launch
            }
            tabs.add(TabState(id, file))
            activeId = id
            editor?.openDoc(id, text, FileOps.languageFor(file))
            if (line != null) editor?.gotoLine(line, column)
            status = "Opened ${file.name}"
        }
    }

    fun activateTab(id: String) {
        if (tabs.none { it.id == id }) return
        activeId = id
        editor?.activate(id)
    }

    fun requestCloseTab(id: String) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        if (!tab.dirty) {
            closeTab(id)
            return
        }
        dialog = DialogState.Confirm(
            "Unsaved changes",
            "Save ${tab.file.name} before closing?",
            "Save",
            "Discard",
            { saveTab(id) { closeTab(id) } },
            { closeTab(id) }
        )
    }

    private fun closeTab(id: String) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        tabs.removeAt(index)
        editor?.closeDoc(id)
        if (activeId == id) {
            val next = tabs.getOrNull(index) ?: tabs.getOrNull(index - 1)
            activeId = next?.id
            if (next != null) editor?.activate(next.id) else cursorText = "Ln 1, Col 1"
        }
    }

    fun saveTab(id: String, after: (() -> Unit)? = null) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        val controller = editor ?: return
        controller.getText(id) { text ->
            if (text == null) {
                status = "Nothing to save"
                return@getText
            }
            viewModelScope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { tab.file.writeText(text) } }
                result.onSuccess {
                    controller.markSaved(id)
                    onDirtyChanged(id, false)
                    status = "Saved ${tab.file.name}"
                    after?.invoke()
                }.onFailure {
                    status = "Save failed: ${it.message ?: "unknown error"}"
                }
            }
        }
    }

    fun saveActive() {
        activeId?.let { saveTab(it) }
    }

    fun saveAll() {
        tabs.filter { it.dirty }.forEach { saveTab(it.id) }
    }

    private fun affectedTabs(file: File): List<TabState> {
        val base = file.absolutePath
        return tabs.filter { it.file.absolutePath == base || it.file.absolutePath.startsWith(base + File.separator) }
    }

    private fun closeAffected(file: File): Boolean {
        val affected = affectedTabs(file)
        if (affected.any { it.dirty }) {
            status = "Save or close unsaved files in ${file.name} first"
            return false
        }
        affected.forEach { closeTab(it.id) }
        return true
    }

    fun promptNewFile(parent: File) {
        dialog = DialogState.Input("New file in ${parent.name}", "", "File name", "Create") { name ->
            FileOps.createFile(parent, name).onSuccess {
                if (!expanded.contains(parent.absolutePath) && parent != projectRoot) expanded.add(parent.absolutePath)
                refreshTree()
                openFile(it)
            }.onFailure { status = it.message ?: "Could not create file" }
        }
    }

    fun promptNewFolder(parent: File) {
        dialog = DialogState.Input("New folder in ${parent.name}", "", "Folder name", "Create") { name ->
            FileOps.createFolder(parent, name).onSuccess {
                if (!expanded.contains(parent.absolutePath) && parent != projectRoot) expanded.add(parent.absolutePath)
                if (!expanded.contains(it.absolutePath)) expanded.add(it.absolutePath)
                refreshTree()
            }.onFailure { status = it.message ?: "Could not create folder" }
        }
    }

    fun promptRename(file: File) {
        dialog = DialogState.Input("Rename", file.name, "New name", "Rename") { name ->
            val wasOpen = tabs.any { it.id == file.absolutePath }
            if (closeAffected(file)) {
                FileOps.rename(file, name).onSuccess {
                    refreshTree()
                    if (wasOpen) openFile(it)
                    status = "Renamed to ${it.name}"
                }.onFailure { status = it.message ?: "Rename failed" }
            }
        }
    }

    fun promptDelete(file: File) {
        dialog = DialogState.Confirm(
            "Delete ${file.name}?",
            if (file.isDirectory) "This folder and everything in it will be removed." else "This file will be removed.",
            "Delete",
            null,
            {
                if (closeAffected(file)) {
                    viewModelScope.launch {
                        val result = withContext(Dispatchers.IO) { FileOps.delete(file) }
                        result.onSuccess { status = "Deleted ${file.name}" }
                            .onFailure { status = it.message ?: "Delete failed" }
                        refreshTree()
                    }
                }
            },
            null
        )
    }

    fun exportProject() {
        val root = projectRoot ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    paths.exports.mkdirs()
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val target = File(paths.exports, "${root.name}-$stamp.zip")
                    ZipOutputStream(target.outputStream().buffered()).use { zip ->
                        root.walkTopDown().filter { it.isFile }.forEach { file ->
                            zip.putNextEntry(ZipEntry(root.name + "/" + file.relativeTo(root).path))
                            file.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                    target
                }
            }
            status = result.fold({ "Exported to ${it.name} in Exports" }, { "Export failed: ${it.message}" })
        }
    }

    fun runSearch() {
        val root = projectRoot
        searchJob?.cancel()
        searchResults.clear()
        if (root == null) {
            searchMessage = "Open a project first"
            return
        }
        if (searchQuery.isBlank()) {
            searchMessage = ""
            return
        }
        searching = true
        searchMessage = "Searching"
        val query = searchQuery
        val case = searchCase
        val regex = searchRegex
        searchJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FileOps.search(root, query, case, regex, 500) { !isActive }
            }
            searching = false
            result.onSuccess {
                searchResults.addAll(it)
                searchMessage = if (it.isEmpty()) "No results" else "${it.size} results" + if (it.size >= 500) " (limit reached)" else ""
            }.onFailure {
                searchMessage = "Invalid pattern: ${it.message}"
            }
        }
    }

    fun newTerminal(initialCommand: String? = null) {
        terminalOpen = true
        terminalCounter++
        val tab = TerminalTab(terminalCounter, "sh $terminalCounter")
        terminals.add(tab)
        activeTerminal = terminals.lastIndex
        viewModelScope.launch {
            withContext(Dispatchers.IO) { python.writeShellRc() }
            val cwd = projectRoot ?: paths.home
            val spec = ShellSpec("/system/bin/sh", listOf("-i"), cwd, python.environment())
            val session = PtySession(
                spec,
                tab.emulator.rows,
                tab.emulator.cols,
                onData = { bytes -> viewModelScope.launch(Dispatchers.Main) { tab.emulator.feed(bytes) } },
                onExit = { code ->
                    viewModelScope.launch(Dispatchers.Main) {
                        tab.exitCode = code
                        tab.emulator.feedText("\r\n[process exited with code $code]\r\n")
                    }
                }
            )
            tab.session = session
            if (!session.start()) {
                tab.session = null
                tab.exitCode = -1
                tab.emulator.feedText("Could not start a shell. The native terminal library failed to load.\r\n")
            } else if (initialCommand != null) {
                tab.send(initialCommand)
            }
        }
    }

    fun closeTerminal(index: Int) {
        val tab = terminals.getOrNull(index) ?: return
        tab.close()
        terminals.removeAt(index)
        activeTerminal = activeTerminal.coerceIn(0, maxOf(0, terminals.lastIndex))
        if (terminals.isEmpty()) terminalOpen = false
    }

    fun toggleTerminal() {
        if (terminalOpen) {
            terminalOpen = false
        } else if (terminals.isEmpty()) {
            newTerminal()
        } else {
            terminalOpen = true
        }
    }

    fun runInTerminal(command: String, cwd: File?) {
        terminalOpen = true
        val line = (cwd?.let { "cd ${FileOps.shellQuote(it.absolutePath)} && " } ?: "") + command + "\n"
        val tab = terminals.getOrNull(activeTerminal)?.takeIf { it.exitCode == null && it.session != null }
        if (tab == null) newTerminal(line) else tab.send(line)
    }

    fun commandFor(file: File): String? {
        val quoted = FileOps.shellQuote(file.absolutePath)
        extensions.runnerFor(file)?.let { return it.replace("{file}", quoted) }
        return when (file.extension.lowercase(Locale.ROOT)) {
            "py" -> "python $quoted"
            "sh" -> "sh $quoted"
            else -> null
        }
    }

    fun canRun(file: File?): Boolean = file != null && commandFor(file) != null

    fun runFile(file: File) {
        val command = commandFor(file)
        if (command == null) {
            status = "No runner for .${file.extension}. Add one with an extension."
            return
        }
        runInTerminal(command, file.parentFile)
    }

    fun runActive() {
        val tab = activeTab ?: return
        if (commandFor(tab.file) == null) {
            status = "No runner for .${tab.file.extension}. Add one with an extension."
            return
        }
        if (tab.dirty) saveTab(tab.id) { runFile(tab.file) } else runFile(tab.file)
    }

    fun runExtensionCommand(command: CommandInfo) {
        runInTerminal(command.shell, projectRoot)
    }

    private fun log(line: String) {
        viewModelScope.launch(Dispatchers.Main) {
            pythonLog.add(line)
            while (pythonLog.size > 400) pythonLog.removeAt(0)
        }
    }

    fun clearPythonLog() {
        pythonLog.clear()
    }

    fun setupPython() {
        if (pythonBusy) return
        viewModelScope.launch {
            pythonBusy = true
            log("Setting up Python ${python.minor} for ${python.abi.processAbi}")
            val ok = python.install()
            if (ok) {
                log("Python is ready")
                refreshPackages()
            } else {
                val state = python.state.value
                log("Setup failed: " + (if (state is PythonState.Failed) state.message else state.toString()))
            }
            pythonBusy = false
        }
    }

    fun refreshPackages() {
        viewModelScope.launch {
            val list = pip.list()
            packages.clear()
            packages.addAll(list)
        }
    }

    private fun pipTask(title: String, block: suspend () -> Int) {
        if (pythonBusy) return
        viewModelScope.launch {
            pythonBusy = true
            log("$ $title")
            val code = block()
            log(if (code == 0) "Done" else "Exited with code $code")
            pythonBusy = false
            refreshPackages()
        }
    }

    fun pipInstall(spec: String) {
        if (spec.isBlank()) return
        pipTask("pip install $spec") { pip.install(spec) { log(it) } }
    }

    fun pipUninstall(name: String) {
        pipTask("pip uninstall $name") { pip.uninstall(name) { log(it) } }
    }

    fun pipUpgrade(name: String) {
        pipTask("pip install --upgrade $name") { pip.upgrade(name) { log(it) } }
    }

    fun installWheel(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "package.whl"
        pipTask("install $name") {
            val stream = resolver.openInputStream(uri)
            if (stream == null) {
                log("Could not read the selected file")
                4
            } else {
                pip.installWheel(name, stream) { log(it) }
            }
        }
    }

    fun checkPythonUpdate() {
        if (pythonBusy) return
        viewModelScope.launch {
            pythonBusy = true
            log("Checking for runtime updates")
            val info = updater.check(settings.pythonManifestUrl)
            updateInfo = info
            log(info.message)
            pythonBusy = false
        }
    }

    fun applyPythonUpdate() {
        val info = updateInfo ?: return
        if (!info.available || pythonBusy) return
        viewModelScope.launch {
            pythonBusy = true
            val result = updater.apply(info) { log(it) }
            result.onSuccess {
                log("Updated to Python $it")
                updateInfo = null
                refreshPackages()
            }.onFailure { log("Update failed: ${it.message}") }
            pythonBusy = false
        }
    }

    fun installExtension(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val stream = resolver.openInputStream(uri) ?: return@withContext Result.failure<ExtensionInfo>(IllegalStateException("Could not read the file"))
                stream.use { extensions.install(it) }
            }
            status = result.fold({ "Installed ${it.name}" }, { "Install failed: ${it.message}" })
        }
    }

    fun removeExtension(extension: ExtensionInfo) {
        extensions.uninstall(extension.id)
        status = "Removed ${extension.name}"
    }

    override fun onCleared() {
        terminals.forEach { it.close() }
        terminals.clear()
        super.onCleared()
    }
}
