package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.data.BoardItemType

enum class NoteDecorationType {
    // 5 Clippings ("قصاصة") margin-only decorations (never touching or overlapping text)
    CLIPPING_CORNER_BRACKETS,
    CLIPPING_DOUBLE_RIM,
    CLIPPING_TOP_DOTS,
    CLIPPING_SIDE_BAR,
    CLIPPING_DIAGONAL_ACCENT,

    // 5 Sticky Notes ("ملاحظة") peelable fridge-note decorations (unchanged)
    PEEL_BOTTOM_LEFT,
    FRIDGE_MAGNET_DOT,
    TOP_CENTER_MASKING_TAPE,
    SIDE_PEEL_TAB,
    DUAL_TOP_CORNER_TAPE
}

enum class NoteCornerStyle {
    // 5 distinct square-based Clipping silhouettes (sharp, rounded, circular/curved, opposite mix, sharp chamfer)
    CLIPPING_SHARP_SQUARE,
    CLIPPING_ROUNDED_SQUARE,
    CLIPPING_CIRCULAR_EDGE,
    CLIPPING_LEAF_MIX,
    CLIPPING_FACET_SHARP,

    // 5 completely separate Sticky Note silhouettes (unchanged)
    NOTE_PEEL_CURL,
    NOTE_PILLOW_SQUIRCLE,
    NOTE_TAPED_TOP,
    NOTE_SIDE_PULL_TAB,
    NOTE_DOME_TWIN_TAPE
}

enum class ClippingColorOrnament {
    DEFAULT_NONE,
    CORNER_DIAMONDS,
    TOP_TICK_DASHES,
    SIDE_MINI_DOTS,
    CORNER_SPARKLES,
    BOTTOM_FLOURISH
}

data class ClippingColorVariant(
    val id: Int,
    val arabicName: String,
    val paperLight: Color,
    val paperDark: Color,
    val lineLight: Color,
    val lineDark: Color,
    val accent: Color,
    val textLight: Color,
    val textDark: Color,
    val ornament: ClippingColorOrnament
)

data class NoteDesignStyle(
    val id: Int,
    val arabicName: String,
    val paperLight: Color,
    val paperDark: Color,
    val lineLight: Color,
    val lineDark: Color,
    val accent: Color,
    val textLight: Color,
    val textDark: Color,
    val decorationType: NoteDecorationType,
    val cornerStyle: NoteCornerStyle,
    val colorOrnament: ClippingColorOrnament = ClippingColorOrnament.DEFAULT_NONE
)

/**
 * Pool A: 5 square-based 3D Paper Clipping ("قصاصة") designs with distinct corner variety
 * (sharp, rounded, circular-curved, mixed sharp/curved, faceted sharp) and varied colors.
 * Decorations stay strictly in outer margins and never interfere with written text.
 * Strictly no black and no purple/violet.
 */
val ClippingDesigns: List<NoteDesignStyle> = listOf(
    NoteDesignStyle(
        id = 0,
        arabicName = "قصاصة حادة الزوايا",
        paperLight = Color(0xFFFCF9F2),
        paperDark = Color(0xFF26241E),
        lineLight = Color(0xFFD6E3EC),
        lineDark = Color(0xFF3E4A52),
        accent = Color(0xFF19649E),
        textLight = Color(0xFF182C38),
        textDark = Color(0xFFF3EFE4),
        decorationType = NoteDecorationType.CLIPPING_CORNER_BRACKETS,
        cornerStyle = NoteCornerStyle.CLIPPING_SHARP_SQUARE
    ),
    NoteDesignStyle(
        id = 1,
        arabicName = "قصاصة دائرية الزوايا",
        paperLight = Color(0xFFEAF8FA),
        paperDark = Color(0xFF152930),
        lineLight = Color(0xFFC2E2EA),
        lineDark = Color(0xFF294854),
        accent = Color(0xFF008B99),
        textLight = Color(0xFF132C36),
        textDark = Color(0xFFE4F3F8),
        decorationType = NoteDecorationType.CLIPPING_DOUBLE_RIM,
        cornerStyle = NoteCornerStyle.CLIPPING_ROUNDED_SQUARE
    ),
    NoteDesignStyle(
        id = 2,
        arabicName = "قصاصة مقوسة الحواف",
        paperLight = Color(0xFFFFF4E6),
        paperDark = Color(0xFF2E2218),
        lineLight = Color(0xFFF0D7B8),
        lineDark = Color(0xFF4F3B2B),
        accent = Color(0xFFD95A2B),
        textLight = Color(0xFF332014),
        textDark = Color(0xFFFCEEE2),
        decorationType = NoteDecorationType.CLIPPING_TOP_DOTS,
        cornerStyle = NoteCornerStyle.CLIPPING_CIRCULAR_EDGE
    ),
    NoteDesignStyle(
        id = 3,
        arabicName = "قصاصة متقابلة الحواف",
        paperLight = Color(0xFFE9FAF2),
        paperDark = Color(0xFF162C25),
        lineLight = Color(0xFFC2E8D8),
        lineDark = Color(0xFF294E43),
        accent = Color(0xFF15947E),
        textLight = Color(0xFF122C24),
        textDark = Color(0xFFE3F6EE),
        decorationType = NoteDecorationType.CLIPPING_SIDE_BAR,
        cornerStyle = NoteCornerStyle.CLIPPING_LEAF_MIX
    ),
    NoteDesignStyle(
        id = 4,
        arabicName = "قصاصة مشطوفة حادة",
        paperLight = Color(0xFFFDEFF2),
        paperDark = Color(0xFF2E1D21),
        lineLight = Color(0xFFF2CED6),
        lineDark = Color(0xFF54333C),
        accent = Color(0xFFD42C44),
        textLight = Color(0xFF361920),
        textDark = Color(0xFFFCEBF0),
        decorationType = NoteDecorationType.CLIPPING_DIAGONAL_ACCENT,
        cornerStyle = NoteCornerStyle.CLIPPING_FACET_SHARP
    )
)

/**
 * Pool B: 5 completely distinct 3D lined peelable Sticky Note ("ملاحظة") shapes & designs.
 * Entirely separate silhouettes & decorations from ClippingDesigns.
 */
val StickyNoteDesigns: List<NoteDesignStyle> = listOf(
    NoteDesignStyle(
        id = 0,
        arabicName = "لاصقة مقشرة",
        paperLight = Color(0xFFFFF6C9),
        paperDark = Color(0xFF312C18),
        lineLight = Color(0xFFECDCA0),
        lineDark = Color(0xFF524926),
        accent = Color(0xFFE0960E),
        textLight = Color(0xFF2F2610),
        textDark = Color(0xFFFAF2D2),
        decorationType = NoteDecorationType.PEEL_BOTTOM_LEFT,
        cornerStyle = NoteCornerStyle.NOTE_PEEL_CURL
    ),
    NoteDesignStyle(
        id = 1,
        arabicName = "ملاحظة بمغناطيس",
        paperLight = Color(0xFFE9FBF2),
        paperDark = Color(0xFF172D24),
        lineLight = Color(0xFFC1EAD7),
        lineDark = Color(0xFF294F40),
        accent = Color(0xFF239B76),
        textLight = Color(0xFF122D22),
        textDark = Color(0xFFE4F7EE),
        decorationType = NoteDecorationType.FRIDGE_MAGNET_DOT,
        cornerStyle = NoteCornerStyle.NOTE_PILLOW_SQUIRCLE
    ),
    NoteDesignStyle(
        id = 2,
        arabicName = "ملاحظة بشريط لاصق",
        paperLight = Color(0xFFE7F5FD),
        paperDark = Color(0xFF162934),
        lineLight = Color(0xFFC2E1F4),
        lineDark = Color(0xFF28485A),
        accent = Color(0xFF1D84C4),
        textLight = Color(0xFF122836),
        textDark = Color(0xFFE3F2FA),
        decorationType = NoteDecorationType.TOP_CENTER_MASKING_TAPE,
        cornerStyle = NoteCornerStyle.NOTE_TAPED_TOP
    ),
    NoteDesignStyle(
        id = 3,
        arabicName = "ملاحظة بتبويب سحب",
        paperLight = Color(0xFFFFEFE7),
        paperDark = Color(0xFF30201A),
        lineLight = Color(0xFFF4CEBE),
        lineDark = Color(0xFF54362C),
        accent = Color(0xFFD94E34),
        textLight = Color(0xFF351D15),
        textDark = Color(0xFFFCECE5),
        decorationType = NoteDecorationType.SIDE_PEEL_TAB,
        cornerStyle = NoteCornerStyle.NOTE_SIDE_PULL_TAB
    ),
    NoteDesignStyle(
        id = 4,
        arabicName = "ملاحظة مقوسة الزوايا",
        paperLight = Color(0xFFFEEBEF),
        paperDark = Color(0xFF311E23),
        lineLight = Color(0xFFF2CBD3),
        lineDark = Color(0xFF56323B),
        accent = Color(0xFFE0526D),
        textLight = Color(0xFF361A20),
        textDark = Color(0xFFFCE9EE),
        decorationType = NoteDecorationType.DUAL_TOP_CORNER_TAPE,
        cornerStyle = NoteCornerStyle.NOTE_DOME_TWIN_TAPE
    )
)

/**
 * 6 selectable color variants for every Clipping shape (strictly no black, no purple/violet).
 * Variant 0 keeps each shape's original default palette for full backwards compatibility.
 * Variants 1..5 add fresh color themes paired with minor outer-margin ornaments.
 */
val ClippingColorVariants: List<ClippingColorVariant> = listOf(
    ClippingColorVariant(
        id = 0,
        arabicName = "الأصلي",
        paperLight = Color(0xFFFCF9F2),
        paperDark = Color(0xFF26241E),
        lineLight = Color(0xFFD6E3EC),
        lineDark = Color(0xFF3E4A52),
        accent = Color(0xFF19649E),
        textLight = Color(0xFF182C38),
        textDark = Color(0xFFF3EFE4),
        ornament = ClippingColorOrnament.DEFAULT_NONE
    ),
    ClippingColorVariant(
        id = 1,
        arabicName = "فيروزي",
        paperLight = Color(0xFFE7F7F9),
        paperDark = Color(0xFF132A30),
        lineLight = Color(0xFFBDE0E8),
        lineDark = Color(0xFF264954),
        accent = Color(0xFF008B99),
        textLight = Color(0xFF122C36),
        textDark = Color(0xFFE2F4F8),
        ornament = ClippingColorOrnament.CORNER_DIAMONDS
    ),
    ClippingColorVariant(
        id = 2,
        arabicName = "عنبري",
        paperLight = Color(0xFFFFF6E3),
        paperDark = Color(0xFF2D2415),
        lineLight = Color(0xFFF0DAB0),
        lineDark = Color(0xFF4F3E23),
        accent = Color(0xFFD98218),
        textLight = Color(0xFF332310),
        textDark = Color(0xFFFBF0DA),
        ornament = ClippingColorOrnament.TOP_TICK_DASHES
    ),
    ClippingColorVariant(
        id = 3,
        arabicName = "زمردي",
        paperLight = Color(0xFFE8FAF0),
        paperDark = Color(0xFF142B22),
        lineLight = Color(0xFFBCE6D1),
        lineDark = Color(0xFF264D3E),
        accent = Color(0xFF1C9366),
        textLight = Color(0xFF112C22),
        textDark = Color(0xFFE1F6EC),
        ornament = ClippingColorOrnament.SIDE_MINI_DOTS
    ),
    ClippingColorVariant(
        id = 4,
        arabicName = "مرجاني",
        paperLight = Color(0xFFFFF0EE),
        paperDark = Color(0xFF2F1E1C),
        lineLight = Color(0xFFF4CEC9),
        lineDark = Color(0xFF553531),
        accent = Color(0xFFD94E3C),
        textLight = Color(0xFF361B18),
        textDark = Color(0xFFFCEBE9),
        ornament = ClippingColorOrnament.CORNER_SPARKLES
    ),
    ClippingColorVariant(
        id = 5,
        arabicName = "سماوي",
        paperLight = Color(0xFFEAF3FC),
        paperDark = Color(0xFF162535),
        lineLight = Color(0xFFC4DCF2),
        lineDark = Color(0xFF2B455E),
        accent = Color(0xFF1D74B8),
        textLight = Color(0xFF13273A),
        textDark = Color(0xFFE4F0FB),
        ornament = ClippingColorOrnament.BOTTOM_FLOURISH
    )
)

const val MAX_CLIPPING_DESIGN_INDEX: Int = 29 // 5 shapes * 6 color variants - 1

fun decodeClippingShapeIndex(designIndex: Int): Int {
    return designIndex.coerceAtLeast(0) % ClippingDesigns.size
}

fun decodeClippingColorVariantIndex(designIndex: Int): Int {
    return (designIndex.coerceAtLeast(0) / ClippingDesigns.size) % ClippingColorVariants.size
}

fun encodeClippingDesignIndex(shapeIndex: Int, colorVariantIndex: Int): Int {
    val safeShape = shapeIndex.coerceIn(0, ClippingDesigns.lastIndex)
    val safeVariant = colorVariantIndex.coerceIn(0, ClippingColorVariants.lastIndex)
    return safeShape + safeVariant * ClippingDesigns.size
}

fun resolveClippingStyle(shapeIndex: Int, colorVariantIndex: Int): NoteDesignStyle {
    val base = ClippingDesigns[shapeIndex.coerceIn(0, ClippingDesigns.lastIndex)]
    val safeVariant = colorVariantIndex.coerceIn(0, ClippingColorVariants.lastIndex)
    if (safeVariant == 0) return base
    val variant = ClippingColorVariants[safeVariant]
    return base.copy(
        paperLight = variant.paperLight,
        paperDark = variant.paperDark,
        lineLight = variant.lineLight,
        lineDark = variant.lineDark,
        accent = variant.accent,
        textLight = variant.textLight,
        textDark = variant.textDark,
        colorOrnament = variant.ornament
    )
}

/** Compatibility alias for tests referencing sticky note designs */
val NoteDesigns: List<NoteDesignStyle>
    get() = StickyNoteDesigns

fun designsForType(type: BoardItemType): List<NoteDesignStyle> {
    return if (type == BoardItemType.CLIPPING) ClippingDesigns else StickyNoteDesigns
}

fun designForItem(type: BoardItemType, designIndex: Int): NoteDesignStyle {
    if (type == BoardItemType.CLIPPING) {
        return resolveClippingStyle(
            shapeIndex = decodeClippingShapeIndex(designIndex),
            colorVariantIndex = decodeClippingColorVariantIndex(designIndex)
        )
    }
    val pool = StickyNoteDesigns
    return pool[designIndex.coerceAtLeast(0) % pool.size]
}
