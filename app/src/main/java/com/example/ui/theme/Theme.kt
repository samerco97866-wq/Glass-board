package com.example.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

data class GlassTokens(
    val isDark: Boolean,
    val palette: AppColorPalette,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorderStart: Color,
    val glassBorderEnd: Color,
    val glassShadow: Color,
    val gridDotColor: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

val LocalGlassTokens = staticCompositionLocalOf {
    GlassTokens(
        isDark = false,
        palette = AppPalettes[0],
        glassSurface = Color(0xCCFFFFFF),
        glassSurfaceElevated = Color(0xE6FFFFFF),
        glassBorderStart = Color(0xE6FFFFFF),
        glassBorderEnd = Color(0x4DFFFFFF),
        glassShadow = Color(0x260F303B),
        gridDotColor = Color(0x29007C8A),
        textPrimary = Color(0xFF152932),
        textSecondary = Color(0xFF4B6470)
    )
}

@Composable
fun GlassWhiteboardTheme(
    darkTheme: Boolean = false,
    paletteIndex: Int = 0,
    content: @Composable () -> Unit
) {
    val palette = AppPalettes[paletteIndex.coerceIn(0, AppPalettes.lastIndex)]

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = Color(0xFFF8FCFD),
            primaryContainer = palette.primary.copy(alpha = 0.25f),
            onPrimaryContainer = Color(0xFFE6F4F6),
            secondary = palette.secondary,
            onSecondary = Color(0xFFFDF8F7),
            secondaryContainer = palette.secondary.copy(alpha = 0.24f),
            onSecondaryContainer = Color(0xFFFDEDEA),
            tertiary = palette.tertiary,
            onTertiary = Color(0xFF1F2B30),
            background = palette.darkCanvasStart,
            onBackground = Color(0xFFECF4F6),
            surface = Color(0xFF162831),
            onSurface = Color(0xFFECF4F6),
            surfaceVariant = Color(0xFF1F3642),
            onSurfaceVariant = Color(0xFFB5CBD4),
            outline = Color(0xFF3E5E6D),
            error = Color(0xFFE55C52),
            onError = Color(0xFFFFF8F7)
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = palette.primary.copy(alpha = 0.14f),
            onPrimaryContainer = Color(0xFF132D35),
            secondary = palette.secondary,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = palette.secondary.copy(alpha = 0.14f),
            onSecondaryContainer = Color(0xFF3B1A16),
            tertiary = palette.tertiary,
            onTertiary = Color(0xFF212B2F),
            background = palette.lightCanvasStart,
            onBackground = Color(0xFF152932),
            surface = Color(0xFFF7FBFD),
            onSurface = Color(0xFF152932),
            surfaceVariant = Color(0xFFE4EFF4),
            onSurfaceVariant = Color(0xFF47606B),
            outline = Color(0xFFB3CBD5),
            error = Color(0xFFC83E37),
            onError = Color(0xFFFFFFFF)
        )
    }

    val glassTokens = if (darkTheme) {
        GlassTokens(
            isDark = true,
            palette = palette,
            glassSurface = Color(0xB8182E38),
            glassSurfaceElevated = Color(0xD91E3742),
            glassBorderStart = Color(0x66FFFFFF),
            glassBorderEnd = Color(0x1AFFFFFF),
            glassShadow = Color(0x5209181E),
            gridDotColor = palette.primary.copy(alpha = 0.24f),
            textPrimary = Color(0xFFECF4F6),
            textSecondary = Color(0xFFB3C9D2)
        )
    } else {
        GlassTokens(
            isDark = false,
            palette = palette,
            glassSurface = Color(0xC7FFFFFF),
            glassSurfaceElevated = Color(0xEBFFFFFF),
            glassBorderStart = Color(0xF2FFFFFF),
            glassBorderEnd = Color(0x66FFFFFF),
            glassShadow = Color(0x220E303C),
            gridDotColor = palette.primary.copy(alpha = 0.16f),
            textPrimary = Color(0xFF152932),
            textSecondary = Color(0xFF47606B)
        )
    }

    BoxWithConstraints(modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
        val adaptiveSpec = remember(maxWidth, maxHeight) {
            computeAdaptiveSpec(maxWidth, maxHeight)
        }
        val adaptiveTypography = remember(adaptiveSpec.textScale) {
            scaledTypography(AppTypography, adaptiveSpec.textScale)
        }

        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalGlassTokens provides glassTokens,
            LocalAdaptiveSpec provides adaptiveSpec
        ) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = adaptiveTypography,
                content = content
            )
        }
    }
}
