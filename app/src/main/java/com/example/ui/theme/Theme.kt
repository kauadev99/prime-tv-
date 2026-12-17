package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PrimeDarkColorScheme = darkColorScheme(
    primary = PrimeGoldBright,
    onPrimary = PrimeObsidian,
    primaryContainer = PrimeGoldContainer,
    onPrimaryContainer = PrimeGoldBright,
    secondary = PrimeGold,
    onSecondary = PrimeObsidian,
    secondaryContainer = PrimeSurfaceHigher,
    onSecondaryContainer = PrimeTextPrimary,
    tertiary = PrimeInfo,
    onTertiary = PrimeObsidian,
    background = PrimeObsidian,
    onBackground = PrimeTextPrimary,
    surface = PrimeSurface,
    onSurface = PrimeTextPrimary,
    surfaceVariant = PrimeSurfaceElevated,
    onSurfaceVariant = PrimeTextSecondary,
    surfaceContainerLowest = PrimeObsidian,
    surfaceContainerLow = PrimeSurface,
    surfaceContainer = PrimeSurfaceElevated,
    surfaceContainerHigh = PrimeSurfaceHigher,
    outline = PrimeBorderSubtle,
    outlineVariant = PrimeGoldMuted,
    error = PrimeError,
    onError = PrimeTextPrimary,
)

val PrimeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PrimeTvTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PrimeDarkColorScheme,
        typography = PrimeTypography,
        shapes = PrimeShapes,
        content = content,
    )
}
