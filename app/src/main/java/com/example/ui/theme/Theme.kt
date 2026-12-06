package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val QuietDeskLightColorScheme = lightColorScheme(
    primary = ForestPine,
    onPrimary = ParchmentCard,
    primaryContainer = SageTint,
    onPrimaryContainer = ForestPineDeep,
    secondary = WarmAmber,
    onSecondary = ParchmentCard,
    secondaryContainer = WarmAmberSoft,
    onSecondaryContainer = WarmAmberDark,
    tertiary = ForestPineLight,
    onTertiary = ParchmentCard,
    tertiaryContainer = SageTint,
    onTertiaryContainer = ForestPineDeep,
    background = ParchmentBg,
    onBackground = InkPrimary,
    surface = ParchmentSurface,
    onSurface = InkPrimary,
    surfaceVariant = ParchmentVariant,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ParchmentCard,
    surfaceContainerLow = ParchmentBg,
    surfaceContainer = ParchmentSurface,
    surfaceContainerHigh = ParchmentVariant,
    outline = OutlineWarm,
    outlineVariant = OutlineSubtle,
    error = CrimsonSoft,
    onError = ParchmentCard,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonSoft
)

private val QuietDeskDarkColorScheme = darkColorScheme(
    primary = LuminousSage,
    onPrimary = LuminousSageDark,
    primaryContainer = DarkSageContainer,
    onPrimaryContainer = SageTint,
    secondary = LampAmberLight,
    onSecondary = WarmAmberDark,
    secondaryContainer = LampAmberContainer,
    onSecondaryContainer = WarmAmberSoft,
    tertiary = WarmAmberGlow,
    onTertiary = WarmAmberDark,
    background = MidnightBg,
    onBackground = ParchmentInkDark,
    surface = MidnightSurface,
    onSurface = ParchmentInkDark,
    surfaceVariant = MidnightVariant,
    onSurfaceVariant = ParchmentSubtleDark,
    surfaceContainerLowest = MidnightBg,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightCard,
    surfaceContainerHigh = MidnightVariant,
    outline = OutlineDark,
    outlineVariant = MidnightVariant,
    error = CrimsonLightDark,
    onError = CrimsonDarkContainer,
    errorContainer = CrimsonDarkContainer,
    onErrorContainer = CrimsonLightDark
)

val QuietDeskShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun QuietDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) QuietDeskDarkColorScheme else QuietDeskLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = QuietDeskTypography,
        shapes = QuietDeskShapes,
        content = content
    )
}
