package com.abidsherani.videodownloader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.abidsherani.videodownloader.data.repository.ThemeMode

val SplashLightBg = Color(0xFFF7F9FC)
val SplashDarkBg = Color(0xFF0B1220)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0D6EFD),
    onPrimary = Color.White,
    secondary = Color(0xFF00BFA6),
    background = SplashLightBg,
    surface = Color.White,
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4D9BFF),
    onPrimary = Color(0xFF041E49),
    secondary = Color(0xFF2CE6C8),
    background = SplashDarkBg,
    surface = Color(0xFF131D31),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9)
)

@Composable
fun VideoDownloaderTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        content = content
    )
}
