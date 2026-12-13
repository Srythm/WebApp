package com.webapp.manager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors = lightColorScheme(
    primary = Color(0xFF3F51B5),
    secondary = Color(0xFF5C6BC0),
    tertiary = Color(0xFF006C4C),
)

@Composable
fun WebAppManagerTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFBBC3FF),
        secondary = Color(0xFFC3C5E1),
        tertiary = Color(0xFF71DBAC),
    ) else colors
    MaterialTheme(colorScheme = scheme, content = content)
}
