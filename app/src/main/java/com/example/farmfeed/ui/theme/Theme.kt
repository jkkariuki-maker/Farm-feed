package com.example.farmfeed.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

private val FarmColorScheme = darkColorScheme(
    primary = ForestPrimary,
    onPrimary = Color(0xFF172A1B),
    primaryContainer = ForestPrimaryContainer,
    onPrimaryContainer = ForestOnSurface,
    secondary = ForestSecondary,
    onSecondary = Color(0xFF172A1B),
    secondaryContainer = ForestSurfaceRaised,
    onSecondaryContainer = ForestOnSurface,
    tertiary = ForestTertiary,
    background = ForestBackground,
    onBackground = ForestOnBackground,
    surface = ForestSurface,
    onSurface = ForestOnSurface,
    surfaceVariant = ForestSurfaceRaised,
    onSurfaceVariant = ForestMuted,
    surfaceContainerLowest = Color(0xFF0A211A),
    surfaceContainerLow = ForestSurfaceRaised,
    surfaceContainer = Color(0xFF1C402F),
    surfaceContainerHigh = Color(0xFF224936),
    surfaceContainerHighest = Color(0xFF294F3C),
    outline = ForestOutline,
    error = ForestError,
    errorContainer = ForestWarningSurface,
    onErrorContainer = Color(0xFFFFDAD4)
)

private val FarmShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun FarmFeedTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    // Farmfeed uses a consistent forest palette so screenshots and controls match the design.
    MaterialTheme(
        colorScheme = FarmColorScheme,
        typography = Typography,
        shapes = FarmShapes,
        content = content
    )
}
