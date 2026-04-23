package com.kozudigital.tilia.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val PaionLightColors: ColorScheme = lightColorScheme(
    primary = PaionTeal40,
    onPrimary = PaionTeal99,
    primaryContainer = PaionTeal90,
    onPrimaryContainer = PaionTeal10,
    secondary = PaionCoral50,
    onSecondary = PaionCoral95,
    secondaryContainer = PaionCoral90,
    onSecondaryContainer = PaionCoral10,
    tertiary = PaionAmber50,
    onTertiary = PaionNeutral99,
    tertiaryContainer = PaionAmber90,
    onTertiaryContainer = PaionAmber30,
    background = PaionNeutral99,
    onBackground = PaionNeutral10,
    surface = PaionNeutral99,
    onSurface = PaionNeutral10,
    surfaceVariant = PaionTeal95,
    onSurfaceVariant = PaionTeal30,
    error = PaionError40,
    onError = PaionNeutral99,
    errorContainer = PaionError90,
    onErrorContainer = PaionError40
)

private val PaionDarkColors: ColorScheme = darkColorScheme(
    primary = PaionTeal80,
    onPrimary = PaionTeal20,
    primaryContainer = PaionTeal30,
    onPrimaryContainer = PaionTeal90,
    secondary = PaionCoral80,
    onSecondary = PaionCoral20,
    secondaryContainer = PaionCoral30,
    onSecondaryContainer = PaionCoral90,
    tertiary = PaionAmber80,
    onTertiary = PaionAmber30,
    tertiaryContainer = PaionAmber40,
    onTertiaryContainer = PaionAmber90,
    background = PaionNeutral10,
    onBackground = PaionNeutral90,
    surface = PaionNeutral10,
    onSurface = PaionNeutral90,
    surfaceVariant = PaionTeal20,
    onSurfaceVariant = PaionTeal90,
    error = PaionError80,
    onError = PaionError40 ,
    errorContainer = PaionError40,
    onErrorContainer = PaionError90
)

/**
 * Paion theme — Material 3 Expressive.
 * Falls back to the vibrant teal/coral palette when dynamic color is unavailable.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PaionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> PaionDarkColors
        else -> PaionLightColors
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = PaionTypography,
        motionScheme = PaionMotionScheme,
        content = content
    )
}
