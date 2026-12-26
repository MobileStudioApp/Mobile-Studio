package com.mobilestudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilestudio.Panel
import com.mobilestudio.StudioViewModel
import com.mobilestudio.core.FileOps
import com.mobilestudio.editor.EditorController
import com.mobilestudio.python.PythonState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    vm: StudioViewModel,
    controller: EditorController,
    systemDark: Boolean,
    onPickWheel: () -> Unit,
    onPickExtension: () -> Unit
) {
    val dark = vm.uiDark(systemDark)
    val s = vm.settings
    LaunchedEffect(vm.editorReady, dark, s.themeMode, s.editorTheme, s.fontSize, s.wordWrap, s.tabSize, vm.extensions.revision) {
        if (vm.editorReady) vm.pushEditorConfig(systemDark)
    }
    StudioTheme(dark) {
        val c = LocalStudio.current
        val imeVisible = WindowInsets.isImeVisible
        val density = LocalDensity.current
        val keyboardTakesSpace = WindowInsets.ime.getBottom(density) > with(density) { 160.dp.roundToPx() }
        BoxWithConstraints(Modifier.fillMaxSize().background(c.bg).safeDrawingPadding()) {
            val wide = maxWidth >= 720.dp
            LaunchedEffect(wide) { vm.sidebarOpen = wide }
            BackHandler(enabled = !wide && vm.sidebarOpen) { vm.sidebarOpen = false }

            Column(Modifier.fillMaxSize()) {
                TopBar(vm)
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    ActivityBar(vm)
                    if (wide && vm.sidebarOpen) {
                        Sidebar(vm, onPickWheel, onPickExtension, Modifier.width(280.dp).fillMaxHeight())
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        Column(Modifier.fillMaxSize()) {
                            TabBar(vm)
                            EditorSurface(vm, controller, Modifier.weight(1f).fillMaxWidth())
                            if (imeVisible && !vm.terminalFocused && vm.tabs.isNotEmpty()) SymbolBar(vm)
                            val showTerminal = vm.terminalOpen && !(keyboardTakesSpace && !vm.terminalFocused)
                            if (showTerminal) TerminalPanel(vm, Modifier.fillMaxWidth().fillMaxHeight(0.42f))
                        }
                        if (!wide && vm.sidebarOpen) {
                            Row(Modifier.fillMaxSize()) {
                                Sidebar(vm, onPickWheel, onPickExtension, Modifier.width(300.dp).fillMaxHeight())
                                Box(
                                    Modifier.weight(1f).fillMaxHeight().background(Color(0x99000000)).clickable { vm.sidebarOpen = false }
                                )
                            }
                        }
                    }
                }
                StatusBar(vm)
            }
            vm.dialog?.let { StudioDialog(it) { vm.dialog = null } }
        }
    }
}

@Composable
private fun TopBar(vm: StudioViewModel) {
    val c = LocalStudio.current
    var menu by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        Modifier.fillMaxWidth().height(48.dp).background(c.panel).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Code, null, tint = c.accent, modifier = Modifier.size(20.dp))
        Column(Modifier.padding(start = 8.dp).weight(1f)) {
            Text("Mobile Studio", color = c.fg, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
            val name = vm.projectRoot?.name
            if (name != null) Text(name, color = c.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val tab = vm.activeTab
        if (tab != null) {
            IconButton(onClick = { vm.saveActive() }) { Icon(Icons.Default.Save, "Save", tint = if (tab.dirty) c.accent else c.muted) }
            if (vm.canRun(tab.file)) {
                IconButton(onClick = { keyboard?.hide(); vm.runActive() }) { Icon(Icons.Default.PlayArrow, "Run", tint = Color(0xFF4CAF50)) }
            }
        }
        IconButton(onClick = { if (!vm.terminalOpen) keyboard?.hide(); vm.toggleTerminal() }) {
            Icon(Icons.Default.Terminal, "Terminal", tint = if (vm.terminalOpen) c.accent else c.muted)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More", tint = c.muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Save all") }, onClick = { menu = false; vm.saveAll() })
                DropdownMenuItem(text = { Text("Find in file") }, onClick = { menu = false; vm.editor?.command("find") })
                DropdownMenuItem(text = { Text("New terminal") }, onClick = { menu = false; keyboard?.hide(); vm.newTerminal() })
                if (vm.projectRoot != null) {
                    DropdownMenuItem(text = { Text("Export project as zip") }, onClick = { menu = false; vm.exportProject() })
                }
            }
        }
    }
}

@Composable
private fun ActivityBar(vm: StudioViewModel) {
    val c = LocalStudio.current
    Column(
        Modifier.width(46.dp).fillMaxHeight().background(c.panel2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        ActivityButton(vm, Panel.Explorer, Icons.Default.Folder, "Explorer")
        ActivityButton(vm, Panel.Search, Icons.Default.Search, "Search")
        ActivityButton(vm, Panel.Extensions, Icons.Default.Extension, "Extensions")
        ActivityButton(vm, Panel.Python, Icons.Default.Memory, "Python")
        Box(Modifier.weight(1f))
        ActivityButton(vm, Panel.Settings, Icons.Default.Settings, "Settings")
    }
}

@Composable
private fun ActivityButton(vm: StudioViewModel, panel: Panel, icon: ImageVector, label: String) {
    val c = LocalStudio.current
    val active = vm.panel == panel && vm.sidebarOpen
    IconButton(
        onClick = {
            if (active) {
                vm.sidebarOpen = false
            } else {
                vm.panel = panel
                vm.sidebarOpen = true
            }
        },
        modifier = Modifier.size(46.dp)
    ) {
        Icon(icon, label, tint = if (active) c.accent else c.muted, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun StatusBar(vm: StudioViewModel) {
    val c = LocalStudio.current
    val python by vm.pythonState.collectAsState()
    val tab = vm.activeTab
    Row(
        Modifier.fillMaxWidth().height(26.dp).background(c.status).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(vm.status, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (tab != null) {
            Text(vm.cursorText, color = Color.White, fontSize = 11.sp, maxLines = 1)
            Text("  ${FileOps.languageLabel(FileOps.languageFor(tab.file))}", color = Color.White, fontSize = 11.sp, maxLines = 1)
        }
        val label = when (val p = python) {
            is PythonState.Ready -> "  Py ${p.version}"
            is PythonState.Installing -> "  Py setup"
            PythonState.NeedsSetup -> "  Py not set up"
            is PythonState.Unsupported -> "  No Py"
            else -> ""
        }
        Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1)
    }
}
