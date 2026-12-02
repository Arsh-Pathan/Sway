package com.sway.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

val LocalSwayColors = staticCompositionLocalOf { DarkSwayColors }

object SwayTheme {
    val colors: SwayColors
        @Composable
        get() = LocalSwayColors.current
}

private val DarkColorScheme = darkColorScheme(
    primary = DarkSwayColors.primary,
    onPrimary = DarkSwayColors.onPrimary,
    primaryContainer = DarkSwayColors.elevated,
    onPrimaryContainer = DarkSwayColors.textPrimary,
    secondary = DarkSwayColors.textSecondary,
    onSecondary = Color.Black,
    secondaryContainer = DarkSwayColors.card,
    onSecondaryContainer = DarkSwayColors.textPrimary,
    background = DarkSwayColors.background,
    onBackground = DarkSwayColors.textPrimary,
    surface = DarkSwayColors.surface,
    onSurface = DarkSwayColors.textPrimary,
    surfaceVariant = DarkSwayColors.card,
    onSurfaceVariant = DarkSwayColors.textSecondary,
    outline = DarkSwayColors.cardBorder,
    outlineVariant = Color(0xFF3F3F46),
    error = DarkSwayColors.dangerText,
    onError = Color.Black
)

private val LightColorScheme = lightColorScheme(
    primary = LightSwayColors.primary,
    onPrimary = LightSwayColors.onPrimary,
    primaryContainer = LightSwayColors.elevated,
    onPrimaryContainer = LightSwayColors.textPrimary,
    secondary = LightSwayColors.textSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSwayColors.card,
    onSecondaryContainer = LightSwayColors.textPrimary,
    background = LightSwayColors.background,
    onBackground = LightSwayColors.textPrimary,
    surface = LightSwayColors.surface,
    onSurface = LightSwayColors.textPrimary,
    surfaceVariant = LightSwayColors.surfaceVariant,
    onSurfaceVariant = LightSwayColors.textSecondary,
    outline = LightSwayColors.cardBorder,
    outlineVariant = Color(0xFFCBD2E0),
    error = LightSwayColors.dangerText,
    onError = Color.White
)

@Composable
fun SwayTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val swayColors = if (darkTheme) DarkSwayColors else LightSwayColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalSwayColors provides swayColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            content = content
        )
    }
}
