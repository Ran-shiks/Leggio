package app.leggio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colors that Material 3 has no role for. */
@Immutable
class ExtraColors(
    val success: Color,
)

val CoverPlaceholderTones =
    listOf(
        CoverPlaceholder1,
        CoverPlaceholder2,
        CoverPlaceholder3,
        CoverPlaceholder4,
        CoverPlaceholder5,
        CoverPlaceholder6,
    )

val HighlightColors = listOf(Highlight1Yellow, Highlight2Green, Highlight3Blue, Highlight4Pink, Highlight5Orange)

private val LightExtra = ExtraColors(success = LightSuccess)
private val DarkExtra = ExtraColors(success = DarkSuccess)
private val LocalExtraColors = staticCompositionLocalOf { LightExtra }

val MaterialTheme.extraColors: ExtraColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtraColors.current

// Roles the design does not name (tertiary, inverse, dim/bright) reuse its warm tones, never the violet defaults.
private val LightScheme =
    lightColorScheme(
        primary = LightPrimary,
        onPrimary = LightOnPrimary,
        primaryContainer = LightPrimaryContainer,
        onPrimaryContainer = LightOnPrimaryContainer,
        inversePrimary = DarkPrimary,
        secondary = LightSecondary,
        onSecondary = LightOnSecondary,
        secondaryContainer = LightSecondaryContainer,
        onSecondaryContainer = LightOnSecondaryContainer,
        tertiary = LightSecondary,
        onTertiary = LightOnSecondary,
        tertiaryContainer = LightSecondaryContainer,
        onTertiaryContainer = LightOnSecondaryContainer,
        background = LightSurface,
        onBackground = LightOnSurface,
        surface = LightSurface,
        onSurface = LightOnSurface,
        surfaceVariant = LightSurfaceContainerHighest,
        onSurfaceVariant = LightOnSurfaceVariant,
        surfaceTint = LightPrimary,
        inverseSurface = LightOnSurface,
        inverseOnSurface = LightSurface,
        error = LightError,
        onError = LightOnError,
        errorContainer = LightErrorContainer,
        onErrorContainer = LightOnErrorContainer,
        outline = LightOutline,
        outlineVariant = LightOutlineVariant,
        scrim = Color.Black,
        surfaceBright = LightSurface,
        surfaceDim = LightSurfaceContainerHighest,
        surfaceContainerLowest = LightSurface,
        surfaceContainerLow = LightSurfaceContainerLow,
        surfaceContainer = LightSurfaceContainer,
        surfaceContainerHigh = LightSurfaceContainerHigh,
        surfaceContainerHighest = LightSurfaceContainerHighest,
    )

private val DarkScheme =
    darkColorScheme(
        primary = DarkPrimary,
        onPrimary = DarkOnPrimary,
        primaryContainer = DarkPrimaryContainer,
        onPrimaryContainer = DarkOnPrimaryContainer,
        inversePrimary = LightPrimary,
        secondary = DarkSecondary,
        onSecondary = DarkOnSecondary,
        secondaryContainer = DarkSecondaryContainer,
        onSecondaryContainer = DarkOnSecondaryContainer,
        tertiary = DarkSecondary,
        onTertiary = DarkOnSecondary,
        tertiaryContainer = DarkSecondaryContainer,
        onTertiaryContainer = DarkOnSecondaryContainer,
        background = DarkSurface,
        onBackground = DarkOnSurface,
        surface = DarkSurface,
        onSurface = DarkOnSurface,
        surfaceVariant = DarkSurfaceContainerHighest,
        onSurfaceVariant = DarkOnSurfaceVariant,
        surfaceTint = DarkPrimary,
        inverseSurface = DarkOnSurface,
        inverseOnSurface = DarkSurface,
        error = DarkError,
        onError = DarkOnError,
        errorContainer = DarkErrorContainer,
        onErrorContainer = DarkOnErrorContainer,
        outline = DarkOutline,
        outlineVariant = DarkOutlineVariant,
        scrim = Color.Black,
        surfaceBright = DarkSurfaceContainerHighest,
        surfaceDim = DarkSurface,
        surfaceContainerLowest = DarkSurface,
        surfaceContainerLow = DarkSurfaceContainerLow,
        surfaceContainer = DarkSurfaceContainer,
        surfaceContainerHigh = DarkSurfaceContainerHigh,
        surfaceContainerHighest = DarkSurfaceContainerHighest,
    )

/** The app theme. Dynamic colors are off on purpose: the app always uses its own palette. */
@Composable
fun LeggioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalExtraColors provides if (darkTheme) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = LeggioTypography,
            shapes = LeggioMaterialShapes,
            content = content,
        )
    }
}
