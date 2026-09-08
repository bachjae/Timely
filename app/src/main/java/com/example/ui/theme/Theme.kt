package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Slate900,
    primaryContainer = Slate800,
    onPrimaryContainer = Color.White,
    secondary = AccentIndigo,
    onSecondary = Color.White,
    secondaryContainer = Slate800,
    onSecondaryContainer = Color.White,
    tertiary = AccentEmerald,
    background = BackgroundDark,
    onBackground = TextPrimaryDark,
    surface = SurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = OutlineDark
)

private val LightColorScheme = lightColorScheme(
    primary = Slate900,
    onPrimary = Color.White,
    primaryContainer = Slate100,
    onPrimaryContainer = Slate900,
    secondary = AccentIndigo,
    onSecondary = Color.White,
    secondaryContainer = AccentIndigoBg,
    onSecondaryContainer = AccentIndigo,
    tertiary = AccentEmerald,
    background = BackgroundLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = OutlineLight
)

@Composable
fun AutoPlanTheme(
    // Light-only for this redesign pass -- dark mode is a deliberate, separate follow-up.
    // (isSystemInDarkTheme() is intentionally not wired up yet; pass darkTheme=true to preview it.)
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false, // Keep the intentional curated periwinkle/pastel design
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

/**
 * Legacy alias kept for any preview or entry point still referring to the template's theme name.
 *
 * It deliberately does *not* default to [isSystemInDarkTheme]. Dark mode is unfinished: the
 * screens still paint a number of surfaces with literal light colours, so switching the scheme
 * under them produces dark-on-dark text rather than a dark theme. Until that pass happens, a
 * device in dark mode gets the light design, which is legible, instead of a broken one.
 */
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    AutoPlanTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, content = content)
}

