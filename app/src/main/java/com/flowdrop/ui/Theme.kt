package com.flowdrop.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val FlowBase = Color(0xFF0A0A0A)
val FlowCard = Color(0xFF161616)
val FlowAccent = Color(0xFFE53E3E)
val FlowText = Color(0xFFF5F5F5)
val FlowTextDim = Color(0xFF9A9A9A)

private val FlowDarkScheme = darkColorScheme(
    primary = FlowAccent,
    onPrimary = Color.White,
    background = FlowBase,
    onBackground = FlowText,
    surface = FlowCard,
    onSurface = FlowText,
    surfaceVariant = FlowCard,
    onSurfaceVariant = FlowTextDim
)

@Composable
fun FlowDropTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FlowDarkScheme, content = content)
}
