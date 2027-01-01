package com.synoraide.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = GeometricPrimary,
    onPrimary = GeometricOnPrimary,
    background = GeometricBackground,
    onBackground = GeometricTextPrimary,
    surface = GeometricSurface,
    onSurface = GeometricTextPrimary,
    surfaceVariant = GeometricSurface,
    onSurfaceVariant = GeometricTextSecondary,
    outline = GeometricBorder,
    secondaryContainer = GeometricSecondaryContainer,
    onSecondaryContainer = GeometricTextPrimary
  )

private val LightColorScheme = DarkColorScheme // IDE is consistently dark for Synora IDE theme consistency

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true, // Force dark theme to match Geometric Balance IDE look
  dynamicColor: Boolean = false, // Disable dynamic colors to preserve exact theme aesthetics
  content: @Composable () -> Unit,
) {
  val colorScheme = DarkColorScheme

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
