package app.stickerhub.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Spec Section 8.1.B tonal surface hierarchy with verified WCAG AA/AAA contrast
val LightBackground = Color(0xFFFAF9FB)
val LightSurface = Color(0xFFFAF9FB)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF5F4F7)
val LightSurfaceContainer = Color(0xFFF0EFF3)
val LightSurfaceContainerHigh = Color(0xFFEBEAEF)
val LightSurfaceContainerHighest = Color(0xFFE4E3E9)

val LightOnSurface = Color(0xFF1B1B1F)
val LightOnSurfaceVariant = Color(0xFF5A5A63)
val LightPrimary = Color(0xFF4A5FC1)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFE0E5FF)
val LightOnPrimaryContainer = Color(0xFF172566)
val LightSecondary = Color(0xFF595E72)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFDEE2F9)
val LightOnSecondaryContainer = Color(0xFF161B2C)
val LightTertiary = Color(0xFF745470)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFFFD7F7)
val LightOnTertiaryContainer = Color(0xFF2B122A)
val LightError = Color(0xFFB3261E)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFF9DEDC)
val LightOnErrorContainer = Color(0xFF410E0B)
val LightOutline = Color(0xFF767680)
val LightOutlineVariant = Color(0x1F1B1B1F) // ~12% onSurface for hairline dividers

val DarkBackground = Color(0xFF121316)
val DarkSurface = Color(0xFF121316)
val DarkSurfaceContainerLowest = Color(0xFF0E0F12)
val DarkSurfaceContainerLow = Color(0xFF17181C)
val DarkSurfaceContainer = Color(0xFF1C1D21)
val DarkSurfaceContainerHigh = Color(0xFF222327)
val DarkSurfaceContainerHighest = Color(0xFF292A2F)

val DarkOnSurface = Color(0xFFE3E2E6)
val DarkOnSurfaceVariant = Color(0xFFA9A9B3)
val DarkPrimary = Color(0xFFAEBBFF)
val DarkOnPrimary = Color(0xFF1C2B7A)
val DarkPrimaryContainer = Color(0xFF2E3F99)
val DarkOnPrimaryContainer = Color(0xFFE0E5FF)
val DarkSecondary = Color(0xFFC2C5DD)
val DarkOnSecondary = Color(0xFF2B3042)
val DarkSecondaryContainer = Color(0xFF414659)
val DarkOnSecondaryContainer = Color(0xFFDEE2F9)
val DarkTertiary = Color(0xFFE3BADA)
val DarkOnTertiary = Color(0xFF422740)
val DarkTertiaryContainer = Color(0xFF5A3D57)
val DarkOnTertiaryContainer = Color(0xFFFFD7F7)
val DarkError = Color(0xFFF2B8B5)
val DarkOnError = Color(0xFF601410)
val DarkErrorContainer = Color(0xFF8C1D18)
val DarkOnErrorContainer = Color(0xFFF9DEDC)
val DarkOutline = Color(0xFF8F8F99)
val DarkOutlineVariant = Color(0x1FE3E2E6) // ~12% onSurface for hairline dividers

// Fixed viewer palette (always dark background + crisp soft-white foreground)
val ViewerBackground = Color(0xFF0B0C0E)
val ViewerScrim = Color(0xB80B0C0E)
val ViewerOnBackground = Color(0xFFF1F1F4)
val ViewerOnBackgroundSecondary = Color(0xFFB5B5BE)

// Checkerboard colors for transparent stickers
val CheckerLightA = Color(0xFFE8E8EC)
val CheckerLightB = Color(0xFFF8F8FA)
val CheckerDarkA = Color(0xFF232429)
val CheckerDarkB = Color(0xFF2E3036)

val StickerHubLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    inverseSurface = DarkSurfaceContainerHigh,
    inverseOnSurface = DarkOnSurface,
    inversePrimary = DarkPrimary,
)

val StickerHubDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    inverseSurface = LightSurfaceContainerHigh,
    inverseOnSurface = LightOnSurface,
    inversePrimary = LightPrimary,
)
