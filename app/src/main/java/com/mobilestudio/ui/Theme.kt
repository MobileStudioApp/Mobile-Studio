package com.mobilestudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
class StudioColors(
    val dark: Boolean,
    val bg: Color,
    val panel: Color,
    val panel2: Color,
    val border: Color,
    val fg: Color,
    val muted: Color,
    val accent: Color,
    val status: Color,
    val danger: Color,
    val folder: Color
)

val DarkStudioColors = StudioColors(
    dark = true,
    bg = Color(0xFF17191F),
    panel = Color(0xFF20232B),
    panel2 = Color(0xFF292D37),
    border = Color(0xFF343944),
    fg = Color(0xFFE7EAF0),
    muted = Color(0xFF9BA3B4),
    accent = Color(0xFF65A9FF),
    status = Color(0xFF245B91),
    danger = Color(0xFFFF6B6B),
    folder = Color(0xFFE5BD68)
)

val LightStudioColors = StudioColors(
    dark = false,
    bg = Color(0xFFFFFFFF),
    panel = Color(0xFFF3F4F6),
    panel2 = Color(0xFFE5E7EB),
    border = Color(0xFFD1D5DB),
    fg = Color(0xFF1F2430),
    muted = Color(0xFF6B7280),
    accent = Color(0xFF2563EB),
    status = Color(0xFF2563EB),
    danger = Color(0xFFDC2626),
    folder = Color(0xFFB7791F)
)

val LocalStudio = staticCompositionLocalOf { DarkStudioColors }

@Composable
fun StudioTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkStudioColors else LightStudioColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent,
            background = c.bg,
            surface = c.panel,
            onBackground = c.fg,
            onSurface = c.fg,
            surfaceVariant = c.panel2,
            onSurfaceVariant = c.muted
        )
    } else {
        lightColorScheme(
            primary = c.accent,
            background = c.bg,
            surface = c.panel,
            onBackground = c.fg,
            onSurface = c.fg,
            surfaceVariant = c.panel2,
            onSurfaceVariant = c.muted
        )
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalStudio provides c, content = content)
    }
}
