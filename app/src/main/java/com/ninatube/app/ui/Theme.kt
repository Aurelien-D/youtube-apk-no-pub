package com.ninatube.app.ui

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

private val Dark = darkColorScheme(
    primary = Color(0xFF7FE3D4),
    onPrimary = Color(0xFF003731),
    secondaryContainer = Color(0xFF1F4E48),
    onSecondaryContainer = Color(0xFFCDF5EC),
    background = Color(0xFF0E1514),
    surface = Color(0xFF0E1514),
)

private val Light = lightColorScheme(
    primary = Color(0xFF006A5F),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFCDE8E2),
    onSecondaryContainer = Color(0xFF06201C),
    background = Color(0xFFF5FBF8),
    surface = Color(0xFFF5FBF8),
)

/** Couleurs du fond d'écran à partir d'Android 12, palette de l'application avant. */
@Composable
fun NinaTubeTheme(dynamic: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    MaterialTheme(
        colorScheme = when {
            dynamic && dark -> dynamicDarkColorScheme(context)
            dynamic -> dynamicLightColorScheme(context)
            dark -> Dark
            else -> Light
        },
        content = content,
    )
}
