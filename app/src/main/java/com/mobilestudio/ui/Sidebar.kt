package com.mobilestudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilestudio.Panel
import com.mobilestudio.StudioViewModel
import com.mobilestudio.core.FileOps
import com.mobilestudio.python.PythonState
import java.io.File

@Composable
fun Sidebar(vm: StudioViewModel, onPickWheel: () -> Unit, onPickExtension: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalStudio.current
    Column(modifier.background(c.panel)) {
        when (vm.panel) {
            Panel.Explorer -> ExplorerPanel(vm)
            Panel.Search -> SearchPanel(vm)
            Panel.Extensions -> ExtensionsPanel(vm, onPickExtension)
            Panel.Python -> PythonPanel(vm, onPickWheel)
            Panel.Settings -> SettingsPanel(vm)
        }
    }
}

@Composable
private fun HeaderRow(title: String, content: @Composable () -> Unit = {}) {
    val c = LocalStudio.current
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title.uppercase(), color = c.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        content()
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(icon, description, tint = LocalStudio.current.muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ExplorerPanel(vm: StudioViewModel) {
    val c = LocalStudio.current
    val root = vm.projectRoot
    if (root == null) {
        ProjectList(vm)
        return
    }
    var menu by remember { mutableStateOf(false) }
    HeaderRow(root.name) {
        SmallIcon(Icons.Default.NoteAdd, "New file") { vm.promptNewFile(root) }
        SmallIcon(Icons.Default.CreateNewFolder, "New folder") { vm.promptNewFolder(root) }
        SmallIcon(Icons.Default.Refresh, "Refresh") { vm.refreshTree() }
        Box {
            SmallIcon(Icons.Default.MoreVert, "More") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Export as zip") }, onClick = { menu = false; vm.exportProject() })
                DropdownMenuItem(text = { Text("Switch project") }, onClick = { menu = false; vm.closeProject() })
            }
        }
    }
    if (vm.tree.isEmpty()) {
        Text("This folder is empty. Create a file with the buttons above.", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
    }
    LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState()) {
        items(vm.tree, key = { it.file.absolutePath }) { node -> TreeRow(vm, node) }
    }
}

@Composable
private fun TreeRow(vm: StudioViewModel, node: FileOps.Node) {
    val c = LocalStudio.current
    val file = node.file
    var menu by remember { mutableStateOf(false) }
    val selected = vm.activeId == file.absolutePath
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) c.panel2 else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { if (file.isDirectory) vm.toggleFolder(file) else vm.openFile(file) }
            .padding(start = (8 + node.depth * 14).dp, end = 0.dp)
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (file.isDirectory) {
            Icon(if (node.expanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight, null, tint = c.muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Default.Folder, null, tint = c.folder, modifier = Modifier.size(16.dp))
        } else {
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Default.InsertDriveFile, null, tint = c.muted, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(file.name, color = c.fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.MoreVert, "Actions", tint = c.muted, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val parent = if (file.isDirectory) file else file.parentFile ?: file
                DropdownMenuItem(text = { Text("New file") }, onClick = { menu = false; vm.promptNewFile(parent) })
                DropdownMenuItem(text = { Text("New folder") }, onClick = { menu = false; vm.promptNewFolder(parent) })
                if (!file.isDirectory && vm.canRun(file)) {
                    DropdownMenuItem(text = { Text("Run") }, onClick = { menu = false; vm.runFile(file) })
                }
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; vm.promptRename(file) })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; vm.promptDelete(file) })
            }
        }
    }
}

@Composable
private fun ProjectList(vm: StudioViewModel) {
    val c = LocalStudio.current
    LaunchedEffect(Unit) { vm.refreshProjects() }
    HeaderRow("Projects")
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionChip("New project", { vm.promptNewProject() }, Modifier.fillMaxWidth())
        Text("Stored in Android/media/com.mobilestudio/Projects", color = c.muted, fontSize = 11.sp)
    }
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        items(vm.projects, key = { it.absolutePath }) { dir ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.openProject(dir) }.padding(horizontal = 12.dp).height(42.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Folder, null, tint = c.folder, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(dir.name, color = c.fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SearchPanel(vm: StudioViewModel) {
    val c = LocalStudio.current
    HeaderRow("Search")
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioTextField(
            vm.searchQuery, { vm.searchQuery = it }, "Search in project",
            imeAction = androidx.compose.ui.text.input.ImeAction.Search, onImeAction = { vm.runSearch() }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ToggleChip("Aa", vm.searchCase) { vm.searchCase = it }
            ToggleChip(".*", vm.searchRegex) { vm.searchRegex = it }
            Spacer(Modifier.weight(1f))
            ActionChip("Search", { vm.runSearch() })
        }
        Text(vm.searchMessage, color = c.muted, fontSize = 11.sp)
    }
    val root = vm.projectRoot
    LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
        items(vm.searchResults) { hit ->
            Column(
                Modifier.fillMaxWidth().clickable { vm.openFile(hit.file, hit.line, hit.column) }.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                val relative = if (root != null) hit.file.relativeTo(root).path else hit.file.name
                Text("$relative:${hit.line}", color = c.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hit.text, color = c.fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ExtensionsPanel(vm: StudioViewModel, onPick: () -> Unit) {
    val c = LocalStudio.current
    HeaderRow("Extensions")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionChip("Install from .zip", onPick, Modifier.fillMaxWidth())
        if (vm.extensions.items.isEmpty()) {
            Text(
                "No extensions installed. An extension is a zip with an extension.json that can add editor themes, snippets, shell commands and file runners.",
                color = c.muted, fontSize = 12.sp, lineHeight = 17.sp
            )
        }
        vm.extensions.items.forEach { ext ->
            Column(Modifier.fillMaxWidth().background(c.panel2, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ext.name, color = c.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("v${ext.version}", color = c.muted, fontSize = 11.sp)
                    }
                    Switch(checked = ext.enabled, onCheckedChange = { vm.extensions.setEnabled(ext.id, it) })
                }
                if (ext.description.isNotEmpty()) Text(ext.description, color = c.muted, fontSize = 12.sp)
                val parts = ArrayList<String>()
                if (ext.themes.isNotEmpty()) parts.add("${ext.themes.size} themes")
                if (ext.snippets.length() > 0) parts.add("${ext.snippets.length()} snippets")
                if (ext.commands.isNotEmpty()) parts.add("${ext.commands.size} commands")
                if (ext.runners.isNotEmpty()) parts.add("${ext.runners.size} runners")
                if (parts.isNotEmpty()) Text(parts.joinToString(" · "), color = c.muted, fontSize = 11.sp)
                if (ext.enabled) {
                    ext.commands.forEach { command ->
                        ActionChip("Run: ${command.title}", { vm.runExtensionCommand(command) }, Modifier.fillMaxWidth())
                    }
                }
                ActionChip("Remove", { vm.removeExtension(ext) }, danger = true)
            }
        }
    }
}

@Composable
private fun PythonPanel(vm: StudioViewModel, onPickWheel: () -> Unit) {
    val c = LocalStudio.current
    val state by vm.pythonState.collectAsState()
    var spec by remember { mutableStateOf("") }
    HeaderRow("Python")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().background(c.panel2, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val (title, detail) = when (val s = state) {
                PythonState.Checking -> "Checking" to ""
                is PythonState.Unsupported -> "Not available on this device" to s.reason
                is PythonState.NotBundled -> "Interpreter not packaged" to s.reason
                PythonState.NeedsSetup -> "Ready to set up" to "Unpacks the standard library and installs pip."
                is PythonState.Installing -> "Working" to s.step
                is PythonState.Ready -> "Python ${s.version}" to "Runtime installed"
                is PythonState.Failed -> "Setup failed" to s.message
            }
            Text(title, color = c.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (detail.isNotEmpty()) Text(detail, color = c.muted, fontSize = 12.sp)
            Text(
                "Device ABIs: ${vm.python.abi.deviceAbis.joinToString()}\nRunning as: ${vm.python.abi.processAbi}",
                color = c.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace
            )
        }
        val ready = state is PythonState.Ready
        if (state is PythonState.NeedsSetup || state is PythonState.Failed) {
            ActionChip("Set up Python", { vm.setupPython() }, Modifier.fillMaxWidth(), enabled = !vm.pythonBusy)
        }
        if (ready) {
            SectionLabel("Packages", Modifier.padding(horizontal = 0.dp))
            StudioTextField(
                spec, { spec = it }, "pip install  e.g. requests numpy==2.1",
                imeAction = androidx.compose.ui.text.input.ImeAction.Go, monospace = true,
                onImeAction = { vm.pipInstall(spec); spec = "" }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionChip("Install", { vm.pipInstall(spec); spec = "" }, enabled = !vm.pythonBusy && spec.isNotBlank())
                ActionChip("Install .whl", onPickWheel, enabled = !vm.pythonBusy)
                ActionChip("Refresh", { vm.refreshPackages() }, enabled = !vm.pythonBusy)
            }
            vm.packages.forEach { pkg ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(pkg.name, color = c.fg, fontSize = 13.sp)
                        Text(pkg.version, color = c.muted, fontSize = 11.sp)
                    }
                    ActionChip("Upgrade", { vm.pipUpgrade(pkg.name) }, enabled = !vm.pythonBusy)
                    Spacer(Modifier.width(6.dp))
                    ActionChip("Remove", { vm.pipUninstall(pkg.name) }, enabled = !vm.pythonBusy, danger = true)
                }
            }
        }
        SectionLabel("Runtime updates", Modifier.padding(horizontal = 0.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("Check for update", { vm.checkPythonUpdate() }, enabled = !vm.pythonBusy)
            val info = vm.updateInfo
            if (info != null && info.available) ActionChip("Install ${info.remoteVersion}", { vm.applyPythonUpdate() }, enabled = !vm.pythonBusy)
        }
        if (vm.pythonLog.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Output", Modifier.weight(1f).padding(horizontal = 0.dp))
                ActionChip("Clear", { vm.clearPythonLog() })
            }
            Text(
                vm.pythonLog.joinToString("\n"),
                color = c.fg, fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp,
                modifier = Modifier.fillMaxWidth().background(c.bg, RoundedCornerShape(8.dp)).padding(8.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsPanel(vm: StudioViewModel) {
    val c = LocalStudio.current
    val s = vm.settings
    HeaderRow("Settings")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Appearance", color = c.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        ChoiceRow(listOf("system" to "System", "dark" to "Dark", "light" to "Light"), s.themeMode) { s.updateThemeMode(it) }
        Text("Editor theme", color = c.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        vm.extensions.themeChoices().forEach { (key, label) ->
            Row(
                Modifier.fillMaxWidth().clickable { s.updateEditorTheme(key) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, color = if (s.editorTheme == key) c.accent else c.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (s.editorTheme == key) Text("●", color = c.accent, fontSize = 10.sp)
            }
        }
        Text("Editor", color = c.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Stepper("Font size", s.fontSize, { s.updateFontSize(it) })
        Stepper("Tab size", s.tabSize, { s.updateTabSize(it) })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Word wrap", color = c.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(checked = s.wordWrap, onCheckedChange = { s.updateWordWrap(it) })
        }
        Text("Python runtime update source", color = c.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        var url by remember { mutableStateOf(s.pythonManifestUrl) }
        StudioTextField(url, { url = it; s.updatePythonManifestUrl(it) }, "https://example.com/python-manifest.json", monospace = true)
        Text("Must be an https URL serving the manifest described in the README.", color = c.muted, fontSize = 11.sp)
        Spacer(Modifier.height(16.dp))
    }
}
