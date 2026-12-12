package com.novafile.app

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val lightScheme = lightColorScheme(
    primary = Color(0xFF1E5FA8),
    primaryContainer = Color(0xFFD6E6FA),
    secondaryContainer = Color(0xFFE3EAF3),
    surface = Color(0xFFFAFBFD),
    surfaceVariant = Color(0xFFEBEFF5)
)

private val darkScheme = darkColorScheme(
    primary = Color(0xFF9CC4F5),
    primaryContainer = Color(0xFF1D3D63),
    secondaryContainer = Color(0xFF2B3544),
    surface = Color(0xFF111418),
    surfaceVariant = Color(0xFF232A33)
)

@Composable
fun NovaFileTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> darkScheme
        else -> lightScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
