package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 5 modern, bold, 3-color palettes.
 * Strict rule: No black (#000000) and no purple/violet in any palette.
 */
data class AppColorPalette(
    val index: Int,
    val arabicName: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val lightCanvasStart: Color,
    val lightCanvasEnd: Color,
    val darkCanvasStart: Color,
    val darkCanvasEnd: Color
)

val AppPalettes: List<AppColorPalette> = listOf(
    AppColorPalette(
        index = 0,
        arabicName = "نسيم البحر",
        primary = Color(0xFF008B99),    // Luminous Ocean Teal
        secondary = Color(0xFFFF5E4D),  // Vibrant Coral
        tertiary = Color(0xFFF0A518),   // Radiant Gold
        lightCanvasStart = Color(0xFFE3F4F8),
        lightCanvasEnd = Color(0xFFFFF1E6),
        darkCanvasStart = Color(0xFF0C222B),
        darkCanvasEnd = Color(0xFF173138)
    ),
    AppColorPalette(
        index = 1,
        arabicName = "واحة النحاس",
        primary = Color(0xFFD94E34),    // Vivid Terracotta
        secondary = Color(0xFF28855E),  // Lush Emerald Sage
        tertiary = Color(0xFFF2AE49),   // Warm Amber Glow
        lightCanvasStart = Color(0xFFFCEDE4),
        lightCanvasEnd = Color(0xFFE5F6ED),
        darkCanvasStart = Color(0xFF261914),
        darkCanvasEnd = Color(0xFF152920)
    ),
    AppColorPalette(
        index = 2,
        arabicName = "أفق الفيروز",
        primary = Color(0xFF1674B8),    // Bright Cobalt Azure
        secondary = Color(0xFF1FB5A3),  // Electric Mint Lagoon
        tertiary = Color(0xFFFF964F),   // Sunlit Apricot
        lightCanvasStart = Color(0xFFE3F0FC),
        lightCanvasEnd = Color(0xFFFFF0E3),
        darkCanvasStart = Color(0xFF0E2133),
        darkCanvasEnd = Color(0xFF132E30)
    ),
    AppColorPalette(
        index = 3,
        arabicName = "رمان وزمرد",
        primary = Color(0xFFD42C44),    // Vivid Ruby
        secondary = Color(0xFF15947E),  // Bright Jade
        tertiary = Color(0xFFEDA653),   // Honey Ochre
        lightCanvasStart = Color(0xFFFEEAEF),
        lightCanvasEnd = Color(0xFFE6F8F3),
        darkCanvasStart = Color(0xFF29141A),
        darkCanvasEnd = Color(0xFF102924)
    ),
    AppColorPalette(
        index = 4,
        arabicName = "شمس الصباح",
        primary = Color(0xFFE6930B),    // Brilliant Saffron
        secondary = Color(0xFF2088B0),  // Sky Cyan
        tertiary = Color(0xFFE8644F),   // Warm Flamingo Clay
        lightCanvasStart = Color(0xFFFFF5DF),
        lightCanvasEnd = Color(0xFFE4F4FA),
        darkCanvasStart = Color(0xFF261F10),
        darkCanvasEnd = Color(0xFF122733)
    )
)

// 14 Vivid Thread colors used randomly for Detective Board connections (no black, no purple)
val ThreadColorOptions: List<Long> = listOf(
    0xFFD93832L, // Crimson Yarn
    0xFF008B99L, // Ocean Cord
    0xFFE6930BL, // Saffron Twine
    0xFF28855EL, // Emerald Thread
    0xFFFF5E4DL, // Coral String
    0xFF1674B8L, // Cobalt Wire
    0xFF1FB5A3L, // Mint Ribbon
    0xFFD94E34L, // Copper Cord
    0xFFD42C44L, // Ruby Thread
    0xFF2088B0L, // Cerulean Line
    0xFFD4890AL, // Brass Gold Cord
    0xFFE0526DL, // Rose Coral Yarn
    0xFF15947EL, // Jade Twine
    0xFFC85334L  // Sienna String
)

// Extra plain thread colors (distinct from ThreadColorOptions) used when replacing removed styles 3 & 9 (no black, no purple)
val ExtraPlainThreadColors: List<Long> = listOf(
    0xFFF77F00L, // Vivid Tangerine
    0xFF00A896L, // Sea Lagoon Green
    0xFF0077B6L, // Deep Cerulean Blue
    0xFFE56B6FL, // Warm Rose Berry
    0xFF52B788L, // Fresh Meadow Mint
    0xFFE09F3EL  // Warm Honey Mustard
)
