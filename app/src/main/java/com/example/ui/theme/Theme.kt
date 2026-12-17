package com.example.ui.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val Scheme = darkColorScheme(
    primary = TimelyColors.Accent,
    onPrimary = TimelyColors.Inverse,
    primaryContainer = TimelyColors.Raised,
    onPrimaryContainer = TimelyColors.TextPrimary,
    secondary = TimelyColors.TextSecondary,
    onSecondary = TimelyColors.Inverse,
    secondaryContainer = TimelyColors.Raised,
    onSecondaryContainer = TimelyColors.TextPrimary,
    tertiary = TimelyColors.Accent,
    onTertiary = TimelyColors.Inverse,
    tertiaryContainer = TimelyColors.Raised,
    onTertiaryContainer = TimelyColors.TextPrimary,
    inversePrimary = TimelyColors.Canvas,
    inverseSurface = TimelyColors.TextPrimary,
    inverseOnSurface = TimelyColors.Inverse,
    surfaceBright = TimelyColors.Raised,
    surfaceDim = TimelyColors.Well,
    background = TimelyColors.Canvas,
    onBackground = TimelyColors.TextPrimary,
    surface = TimelyColors.Solid,
    onSurface = TimelyColors.TextPrimary,
    surfaceVariant = TimelyColors.Raised,
    onSurfaceVariant = TimelyColors.TextSecondary,
    surfaceContainerLowest = TimelyColors.Canvas,
    surfaceContainerLow = TimelyColors.Well,
    surfaceContainer = TimelyColors.Solid,
    surfaceContainerHigh = TimelyColors.Raised,
    surfaceContainerHighest = TimelyColors.Raised,
    surfaceTint = Color.Transparent,
    outline = TimelyColors.Control,
    outlineVariant = TimelyColors.Divider,
    error = TimelyColors.TextPrimary,
    onError = TimelyColors.Inverse,
    errorContainer = TimelyColors.DestructiveFill,
    onErrorContainer = TimelyColors.TextPrimary,
    scrim = Color.Black
)

private val Typo = Typography(
    displayLarge = TimelyType.Display,
    headlineMedium = TimelyType.TitleL,
    titleLarge = TimelyType.TitleL,
    titleMedium = TimelyType.TitleM,
    titleSmall = TimelyType.BodyStrong,
    bodyLarge = TimelyType.Body,
    bodyMedium = TimelyType.Label,
    bodySmall = TimelyType.Caption,
    labelLarge = TimelyType.BodyStrong,
    labelMedium = TimelyType.Label,
    labelSmall = TimelyType.Caption
)

@Composable
fun TimelyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typo) {
        CompositionLocalProvider(
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = TimelyColors.TextPrimary,
                backgroundColor = TimelyColors.Selected.copy(alpha = 0.3f)
            ),
            content = content
        )
    }
}
