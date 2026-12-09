package com.mobilestudio.ui

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mobilestudio.StudioViewModel
import com.mobilestudio.editor.EditorController

@Composable
fun TabBar(vm: StudioViewModel) {
    val c = LocalStudio.current
    if (vm.tabs.isEmpty()) return
    LazyRow(Modifier.fillMaxWidth().height(40.dp).background(c.panel)) {
        items(vm.tabs, key = { it.id }) { tab ->
            val active = tab.id == vm.activeId
            Row(
                Modifier
                    .height(40.dp)
                    .background(if (active) c.bg else c.panel)
                    .clickable { vm.activateTab(tab.id) }
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tab.file.name,
                    color = if (active) c.fg else c.muted,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (tab.dirty) {
                    Text("  ●", color = c.folder, fontSize = 9.sp)
                }
                IconButton(onClick = { vm.requestCloseTab(tab.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, "Close ${tab.file.name}", tint = c.muted, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
fun EditorSurface(vm: StudioViewModel, controller: EditorController, modifier: Modifier = Modifier) {
    val c = LocalStudio.current
    Box(modifier.background(c.bg)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                val view = controller.obtainWebView()
                (view.parent as? ViewGroup)?.removeView(view)
                view
            }
        )
        if (vm.tabs.isEmpty()) Welcome(vm)
    }
}

@Composable
private fun Welcome(vm: StudioViewModel) {
    val c = LocalStudio.current
    Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Mobile Studio", color = c.fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                if (vm.projectRoot == null) "Create or open a project to start coding" else "Open a file from the explorer",
                color = c.muted, fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionChip("Projects", { vm.sidebarOpen = true; vm.panel = com.mobilestudio.Panel.Explorer })
                ActionChip("Terminal", { vm.toggleTerminal() })
            }
        }
    }
}

@Composable
fun SymbolBar(vm: StudioViewModel) {
    val c = LocalStudio.current
    val editor = vm.editor ?: return
    Row(
        Modifier.fillMaxWidth().background(c.panel).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SymbolKey("TAB") { editor.command("indent") }
        SymbolKey("⇤") { editor.command("outdent") }
        listOf("{", "}", "(", ")", "[", "]", ";", ":", "\"", "'", "<", ">", "=", "/", "\\", "|", "&", "_", "#", "*", "+", "-", "!", "$", "%").forEach { symbol ->
            SymbolKey(symbol) { editor.insert(symbol) }
        }
        IconButton(onClick = { editor.command("undo") }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.AutoMirrored.Filled.Undo, "Undo", tint = c.fg, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { editor.command("redo") }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.AutoMirrored.Filled.Redo, "Redo", tint = c.fg, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { editor.command("find") }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Search, "Find", tint = c.fg, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SymbolKey(label: String, onClick: () -> Unit) {
    val c = LocalStudio.current
    Box(
        Modifier
            .height(34.dp)
            .background(c.panel2, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = c.fg, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
    }
}
