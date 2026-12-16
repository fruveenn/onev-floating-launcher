package com.onev.app.window.ui.theme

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

/**
 * Monochrome design tokens. Every surface, border and text role is grayscale;
 * no accent hue is introduced anywhere in the product.
 */
@Immutable
data class OnevPalette(
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val border: Color,
    val text: Color,
    val secondary: Color,
    val muted: Color,
    val inverseSurface: Color,
    val inverseText: Color,
    val isDark: Boolean,
)

val DarkPalette = OnevPalette(
    background = Color(0xFF000000),
    surface = Color(0xFF090909),
    elevated = Color(0xFF141414),
    border = Color(0xFF262626),
    text = Color(0xFFFAFAFA),
    secondary = Color(0xFFA1A1AA),
    muted = Color(0xFF71717A),
    inverseSurface = Color(0xFFFAFAFA),
    inverseText = Color(0xFF09090B),
    isDark = true,
)

val LightPalette = OnevPalette(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFAFAFA),
    elevated = Color(0xFFF4F4F5),
    border = Color(0xFFE4E4E7),
    text = Color(0xFF09090B),
    secondary = Color(0xFF52525B),
    muted = Color(0xFF71717A),
    inverseSurface = Color(0xFF09090B),
    inverseText = Color(0xFFFAFAFA),
    isDark = false,
)

val LocalOnevPalette = staticCompositionLocalOf { DarkPalette }

object OnevDesign {
    val colors: OnevPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalOnevPalette.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalOnevPalette.current.isDark
}

/** Resolves the "system" theme mode against the platform night-mode setting. */
@Composable
fun resolveDarkTheme(mode: String): Boolean = when (mode) {
    "light" -> false
    "system" -> isSystemInDarkTheme()
    else -> true
}

@Composable
fun OnevTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.inverseSurface,
            onPrimary = palette.inverseText,
            secondary = palette.text,
            onSecondary = palette.background,
            tertiary = palette.secondary,
            onTertiary = palette.background,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.elevated,
            onSurfaceVariant = palette.secondary,
            surfaceContainer = palette.elevated,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.text,
            onError = palette.background,
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = palette.inverseSurface,
            onPrimary = palette.inverseText,
            secondary = palette.text,
            onSecondary = palette.background,
            tertiary = palette.secondary,
            onTertiary = palette.background,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.elevated,
            onSurfaceVariant = palette.secondary,
            surfaceContainer = palette.elevated,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.text,
            onError = palette.background,
            scrim = Color.Black,
        )
    }
    CompositionLocalProvider(LocalOnevPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
