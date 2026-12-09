package com.mobilestudio.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("studio", Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(prefs.getString("themeMode", "system") ?: "system")
        private set
    var editorTheme by mutableStateOf(prefs.getString("editorTheme", "default") ?: "default")
        private set
    var fontSize by mutableIntStateOf(prefs.getInt("fontSize", 14))
        private set
    var wordWrap by mutableStateOf(prefs.getBoolean("wordWrap", false))
        private set
    var tabSize by mutableIntStateOf(prefs.getInt("tabSize", 4))
        private set
    var pythonManifestUrl by mutableStateOf(prefs.getString("pythonManifestUrl", "") ?: "")
        private set
    var lastProject by mutableStateOf(prefs.getString("lastProject", "") ?: "")
        private set
    var disabledExtensions by mutableStateOf(prefs.getStringSet("disabledExtensions", emptySet()) ?: emptySet())
        private set

    fun updateThemeMode(value: String) {
        themeMode = value
        prefs.edit().putString("themeMode", value).apply()
    }

    fun updateEditorTheme(value: String) {
        editorTheme = value
        prefs.edit().putString("editorTheme", value).apply()
    }

    fun updateFontSize(value: Int) {
        fontSize = value.coerceIn(10, 28)
        prefs.edit().putInt("fontSize", fontSize).apply()
    }

    fun updateWordWrap(value: Boolean) {
        wordWrap = value
        prefs.edit().putBoolean("wordWrap", value).apply()
    }

    fun updateTabSize(value: Int) {
        tabSize = value.coerceIn(1, 8)
        prefs.edit().putInt("tabSize", tabSize).apply()
    }

    fun updatePythonManifestUrl(value: String) {
        pythonManifestUrl = value.trim()
        prefs.edit().putString("pythonManifestUrl", pythonManifestUrl).apply()
    }

    fun updateLastProject(value: String) {
        lastProject = value
        prefs.edit().putString("lastProject", value).apply()
    }

    fun updateDisabledExtensions(value: Set<String>) {
        disabledExtensions = value
        prefs.edit().putStringSet("disabledExtensions", HashSet(value)).apply()
    }
}
