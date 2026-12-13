package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.core.model.ThemeMode

private val LuminaLightColorScheme =
  lightColorScheme(
    primary = LuminaBlue,
    onPrimary = Color.White,
    primaryContainer = LuminaBlueSoft,
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = LuminaPurple,
    onSecondary = Color.White,
    secondaryContainer = LuminaPurpleSoft,
    onSecondaryContainer = Color(0xFF4C1D95),
    tertiary = LuminaTeal,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    errorContainer = LightErrorContainer,
  )

private val LuminaDarkColorScheme =
  darkColorScheme(
    primary = LuminaBlueLight,
    onPrimary = Color(0xFF0A2463),
    primaryContainer = LuminaBlueDarkContainer,
    onPrimaryContainer = LuminaBlueSoft,
    secondary = LuminaPurpleLight,
    onSecondary = Color(0xFF2E1065),
    secondaryContainer = LuminaPurpleDarkContainer,
    onSecondaryContainer = LuminaPurpleSoft,
    tertiary = LuminaTealLight,
    onTertiary = Color(0xFF042F2E),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    errorContainer = DarkErrorContainer,
  )

private val LuminaAmoledColorScheme =
  darkColorScheme(
    primary = LuminaBlueLight,
    onPrimary = Color(0xFF0A2463),
    primaryContainer = Color(0xFF172554),
    onPrimaryContainer = LuminaBlueSoft,
    secondary = LuminaPurpleLight,
    onSecondary = Color(0xFF2E1065),
    secondaryContainer = Color(0xFF3B0764),
    onSecondaryContainer = LuminaPurpleSoft,
    tertiary = LuminaTealLight,
    onTertiary = Color(0xFF042F2E),
    background = AmoledBlack,
    onBackground = DarkOnSurface,
    surface = AmoledBlack,
    onSurface = DarkOnSurface,
    surfaceVariant = AmoledSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = AmoledSurfaceLow,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceHigh,
    outline = DarkOutline,
    outlineVariant = AmoledOutlineVariant,
    error = DarkError,
    errorContainer = DarkErrorContainer,
  )

@Composable
fun LuminaTheme(
  themeMode: ThemeMode = ThemeMode.SYSTEM,
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val systemDark = isSystemInDarkTheme()
  val isDark =
    when (themeMode) {
      ThemeMode.SYSTEM -> systemDark
      ThemeMode.LIGHT -> false
      ThemeMode.DARK,
      ThemeMode.AMOLED -> true
    }

  val context = LocalContext.current
  val colorScheme =
    when {
      themeMode == ThemeMode.AMOLED -> {
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val dyn = dynamicDarkColorScheme(context)
          LuminaAmoledColorScheme.copy(
            primary = dyn.primary,
            onPrimary = dyn.onPrimary,
            primaryContainer = dyn.primaryContainer,
            onPrimaryContainer = dyn.onPrimaryContainer,
            secondary = dyn.secondary,
            onSecondary = dyn.onSecondary,
            secondaryContainer = dyn.secondaryContainer,
            onSecondaryContainer = dyn.onSecondaryContainer,
          )
        } else {
          LuminaAmoledColorScheme
        }
      }
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      isDark -> LuminaDarkColorScheme
      else -> LuminaLightColorScheme
    }

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
      }
    }
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = LuminaTypography,
    shapes = LuminaShapes,
    content = content,
  )
}
