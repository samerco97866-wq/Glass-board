package com.example

import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.services.Point2D
import com.example.services.computeBoundaryAnchor
import com.example.services.computeDistinctPinAnchors
import com.example.services.computeFixedPinAnchor
import com.example.services.computeThreadControlPoint
import com.example.services.isPinOccludedByOtherItem
import com.example.ui.AppViewModel
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.ClippingColorOrnament
import com.example.ui.theme.ClippingColorVariants
import com.example.ui.theme.ClippingDesigns
import com.example.ui.theme.ExtraPlainThreadColors
import com.example.ui.theme.MAX_CLIPPING_DESIGN_INDEX
import com.example.ui.theme.NoteCornerStyle
import com.example.ui.theme.StickyNoteDesigns
import com.example.ui.theme.ThreadColorOptions
import com.example.ui.theme.decodeClippingColorVariantIndex
import com.example.ui.theme.decodeClippingShapeIndex
import com.example.ui.theme.designForItem
import com.example.ui.theme.designsForType
import com.example.ui.theme.encodeClippingDesignIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.min

class GlassWhiteboardUnitTest {

    @Test
    fun palettes_countIsFive_andNoBlackOrPurple() {
        assertEquals(5, AppPalettes.size)
        for (p in AppPalettes) {
            val colors = listOf(p.primary, p.secondary, p.tertiary)
            for (c in colors) {
                val r = (c.red * 255).toInt()
                val g = (c.green * 255).toInt()
                val b = (c.blue * 255).toInt()
                assertTrue("Black color prohibited in palette ${p.arabicName}", r + g + b > 60)
                val isPurpleHue = b > g + 35 && r > g + 15 && b > 100
                assertTrue("Purple/violet prohibited in palette ${p.arabicName}", !isPurpleHue)
            }
        }
    }

    @Test
    fun clippingAndStickyNoteDesigns_eachHaveFiveDistinctNonSharedShapesAndDecorations() {
        assertEquals(5, ClippingDesigns.size)
        assertEquals(5, StickyNoteDesigns.size)
        assertEquals((0..4).toList(), ClippingDesigns.map { it.id })
        assertEquals((0..4).toList(), StickyNoteDesigns.map { it.id })
        assertEquals(ClippingDesigns, designsForType(BoardItemType.CLIPPING))
        assertEquals(StickyNoteDesigns, designsForType(BoardItemType.STICKY_NOTE))

        val clippingDecs = ClippingDesigns.map { it.decorationType }.toSet()
        val stickyDecs = StickyNoteDesigns.map { it.decorationType }.toSet()
        assertEquals(5, clippingDecs.size)
        assertEquals(5, stickyDecs.size)
        assertTrue(
            "Clippings and Notes must never share the same decoration pool",
            clippingDecs.intersect(stickyDecs).isEmpty()
        )

        val clippingCorners = ClippingDesigns.map { it.cornerStyle }.toSet()
        val stickyCorners = StickyNoteDesigns.map { it.cornerStyle }.toSet()
        assertEquals(5, clippingCorners.size)
        assertEquals(5, stickyCorners.size)
        assertTrue(
            "Clippings and Notes must never share the same shape/corner pool",
            clippingCorners.intersect(stickyCorners).isEmpty()
        )

        assertEquals(
            setOf(
                NoteCornerStyle.CLIPPING_SHARP_SQUARE,
                NoteCornerStyle.CLIPPING_ROUNDED_SQUARE,
                NoteCornerStyle.CLIPPING_CIRCULAR_EDGE,
                NoteCornerStyle.CLIPPING_LEAF_MIX,
                NoteCornerStyle.CLIPPING_FACET_SHARP
            ),
            clippingCorners
        )

        for (design in ClippingDesigns + StickyNoteDesigns) {
            val r = (design.accent.red * 255).toInt()
            val g = (design.accent.green * 255).toInt()
            val b = (design.accent.blue * 255).toInt()
            assertTrue("Black accent prohibited in ${design.arabicName}", r + g + b > 60)
            val isPurpleHue = b > g + 35 && r > g + 15 && b > 100
            assertTrue("Purple/violet accent prohibited in ${design.arabicName}", !isPurpleHue)
        }
    }

    @Test
    fun threadColors_fourteenStandardPlusSixExtraPlainDisjointAndNoBlackOrPurple() {
        assertEquals(14, ThreadColorOptions.size)
        assertTrue(ExtraPlainThreadColors.size >= 6)
        assertTrue(
            "Extra plain thread colors must be distinct from existing ThreadColorOptions",
            ThreadColorOptions.toSet().intersect(ExtraPlainThreadColors.toSet()).isEmpty()
        )
        for (hex in ThreadColorOptions + ExtraPlainThreadColors) {
            val r = ((hex shr 16) and 0xFF).toInt()
            val g = ((hex shr 8) and 0xFF).toInt()
            val b = (hex and 0xFF).toInt()
            assertTrue(r + g + b > 60)
            val isPurple = b > g + 35 && r > g + 15
            assertTrue(!isPurple)
        }
    }

    @Test
    fun arabicSearchNormalization_matchesNaturally() {
        val target = AppViewModel.normalizeArabic("أفكار السبورة الجديدة")
        val query = AppViewModel.normalizeArabic("افكار السبوره")
        assertTrue(target.contains(query))
    }

    @Test
    fun boundaryAnchor_attachesWithinVisibleBounds() {
        val a = BoardItemEntity(
            id = "a", boardId = "b", type = "CLIPPING", title = "أ",
            x = 100f, y = 100f, width = 200f, height = 160f
        )
        val b = BoardItemEntity(
            id = "b", boardId = "b", type = "IMAGE", title = "",
            x = 600f, y = 100f, width = 200f, height = 160f
        )
        val anchorA = computeBoundaryAnchor(a, b)
        val anchorB = computeBoundaryAnchor(b, a)

        assertTrue(anchorA.x in a.x..(a.x + a.width))
        assertTrue(anchorA.y in a.y..(a.y + a.height))
        assertTrue(anchorB.x in b.x..(b.x + b.width))
        assertTrue(anchorB.y in b.y..(b.y + b.height))
        assertTrue(anchorA.x > a.x + a.width / 2f)
        assertTrue(anchorB.x < b.x + b.width / 2f)
    }

    @Test
    fun fixedPinAnchor_staysLockedToSameSpotOnItemAcrossDrag() {
        val a = BoardItemEntity(
            id = "a", boardId = "b", type = "STICKY_NOTE", title = "",
            x = 120f, y = 200f, width = 220f, height = 190f
        )
        val b = BoardItemEntity(
            id = "b", boardId = "b", type = "CLIPPING", title = "ق",
            x = 580f, y = 240f, width = 230f, height = 195f
        )
        val link = BoardLinkEntity(
            id = "l1",
            boardId = "b",
            fromItemId = a.id,
            toItemId = b.id,
            colorHex = ThreadColorOptions.first(),
            curveOffset = 0.25f,
            styleIndex = 2,
            fromAnchorX = 0.88f,
            fromAnchorY = 0.42f,
            toAnchorX = 0.12f,
            toAnchorY = 0.50f
        )
        val beforeDrag = computeFixedPinAnchor(a, link.fromAnchorX, link.fromAnchorY, b)
        val movedA = a.copy(x = 950f, y = -340f)
        val afterDrag = computeFixedPinAnchor(movedA, link.fromAnchorX, link.fromAnchorY, b)

        // Relative offset inside card bounds must be strictly identical before & after dragging
        assertEquals(beforeDrag.x - a.x, afterDrag.x - movedA.x, 0.001f)
        assertEquals(beforeDrag.y - a.y, afterDrag.y - movedA.y, 0.001f)
    }

    @Test
    fun repeatedLinksBetweenSameItems_produceDistinctNonOverlappingOuterMarginAnchors() {
        val a = BoardItemEntity(
            id = "a", boardId = "b", type = "CLIPPING", title = "أ",
            x = 100f, y = 120f, width = 216f, height = 212f
        )
        val b = BoardItemEntity(
            id = "b", boardId = "b", type = "STICKY_NOTE", title = "",
            x = 460f, y = 120f, width = 220f, height = 210f
        )

        val accumulated = mutableListOf<BoardLinkEntity>()
        val pinsOnA = mutableListOf<Point2D>()
        val pinsOnB = mutableListOf<Point2D>()

        repeat(3) { idx ->
            val (normA, normB) = computeDistinctPinAnchors(a, b, accumulated)
            val link = BoardLinkEntity(
                id = "l_$idx",
                boardId = "b",
                fromItemId = a.id,
                toItemId = b.id,
                colorHex = ThreadColorOptions[idx],
                curveOffset = idx * 20f,
                styleIndex = idx,
                fromAnchorX = normA.first,
                fromAnchorY = normA.second,
                toAnchorX = normB.first,
                toAnchorY = normB.second
            )
            accumulated.add(link)

            val pA = Point2D(a.x + a.width * normA.first, a.y + a.height * normA.second)
            val pB = Point2D(b.x + b.width * normB.first, b.y + b.height * normB.second)

            // Pin must sit strictly on the outer paper margin (within 8f of an edge, never covering interior text)
            val edgeDistA = min(min(pA.x - a.x, a.x + a.width - pA.x), min(pA.y - a.y, a.y + a.height - pA.y))
            val edgeDistB = min(min(pB.x - b.x, b.x + b.width - pB.x), min(pB.y - b.y, b.y + b.height - pB.y))
            assertTrue("Pin on A must sit on outer margin (edgeDist=$edgeDistA)", edgeDistA <= 8f)
            assertTrue("Pin on B must sit on outer margin (edgeDist=$edgeDistB)", edgeDistB <= 8f)

            // Must be well-separated from all previous pins on the same item
            pinsOnA.forEach { prev ->
                assertTrue("Repeated pin on A overlapped previous pin", hypot(pA.x - prev.x, pA.y - prev.y) >= 24f)
            }
            pinsOnB.forEach { prev ->
                assertTrue("Repeated pin on B overlapped previous pin", hypot(pB.x - prev.x, pB.y - prev.y) >= 24f)
            }
            pinsOnA.add(pA)
            pinsOnB.add(pB)
        }
    }

    @Test
    fun selectedToolbarOffset_centersDirectlyAboveItem_andStaysAttachedAcrossEdges() {
        val (xCenter, yCenter) = com.example.ui.screens.computeSelectedToolbarOffset(
            itemX = 100f,
            itemY = 200f,
            itemWidth = 220f,
            itemHeight = 200f,
            panOffsetX = 0f,
            panOffsetY = 0f,
            zoomScale = 1f,
            densityPx = 2f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            barWidthPx = 300f,
            barHeightPx = 56f,
            minTopPx = 140f,
            maxBottomPx = 1900f,
            sideMarginPx = 24f,
            gapPx = 16f
        )
        // Item screen center X = (100 + 110) * 2 = 420 -> toolbar left = 420 - 150 = 270
        assertEquals(270f, xCenter, 0.01f)
        // Item top Y = 200 * 2 = 400 -> toolbar top = 400 - 56 - 16 = 328
        assertEquals(328f, yCenter, 0.01f)

        // Item near left edge still stays right above item clamped to sideMarginPx
        val (xLeft, yLeft) = com.example.ui.screens.computeSelectedToolbarOffset(
            itemX = 10f,
            itemY = 200f,
            itemWidth = 80f,
            itemHeight = 100f,
            panOffsetX = 0f,
            panOffsetY = 0f,
            zoomScale = 1f,
            densityPx = 2f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            barWidthPx = 300f,
            barHeightPx = 56f,
            minTopPx = 140f,
            maxBottomPx = 1900f,
            sideMarginPx = 24f,
            gapPx = 16f
        )
        assertEquals(24f, xLeft, 0.01f)
        assertEquals(328f, yLeft, 0.01f)

        // Item tucked under top header flips directly below item instead of jumping far away
        val (xTop, yTop) = com.example.ui.screens.computeSelectedToolbarOffset(
            itemX = 100f,
            itemY = 40f,
            itemWidth = 220f,
            itemHeight = 160f,
            panOffsetX = 0f,
            panOffsetY = 0f,
            zoomScale = 1f,
            densityPx = 2f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            barWidthPx = 300f,
            barHeightPx = 56f,
            minTopPx = 160f,
            maxBottomPx = 1900f,
            sideMarginPx = 24f,
            gapPx = 16f
        )
        assertEquals(270f, xTop, 0.01f)
        // Item bottom Y = (40 + 160) * 2 = 400 -> toolbar top = 400 + 16 = 416
        assertEquals(416f, yTop, 0.01f)
    }

    @Test
    fun threadControlPoint_tiltsPerpendicularlyAtDiagonalAndVerticalAngles() {
        val start = Point2D(100f, 100f)

        // Vertical span: control point must bow sideways along X normal instead of collapsing into a straight line
        val verticalMid = computeThreadControlPoint(start, Point2D(100f, 400f), curveOffset = 30f, styleIndex = 0)
        assertTrue("Vertical thread must tilt cleanly along X normal", kotlin.math.abs(verticalMid.x - 100f) >= 10f)
        assertEquals(250f, verticalMid.y, 0.01f)

        // 45-degree diagonal span: control point must tilt along (-dy/dist, dx/dist) normal
        val diagMid = computeThreadControlPoint(start, Point2D(400f, 400f), curveOffset = 40f, styleIndex = 0)
        assertTrue("Diagonal thread must shift X perpendicular to angle", diagMid.x < 250f - 10f)
        assertTrue("Diagonal thread must shift Y perpendicular to angle", diagMid.y > 250f + 10f)
    }

    @Test
    fun pinOcclusion_returnsTrueOnlyWhenHigherZItemCoversPinAnchor() {
        val host = BoardItemEntity(
            id = "host", boardId = "b", type = "CLIPPING", title = "أ",
            x = 100f, y = 100f, width = 200f, height = 200f, zIndex = 1
        )
        val lowerOverlap = BoardItemEntity(
            id = "low", boardId = "b", type = "IMAGE", title = "",
            x = 250f, y = 150f, width = 200f, height = 200f, zIndex = 0
        )
        val higherOverlap = BoardItemEntity(
            id = "high", boardId = "b", type = "IMAGE", title = "",
            x = 250f, y = 150f, width = 200f, height = 200f, zIndex = 3
        )
        val pinOnRightEdge = Point2D(295f, 200f)

        assertTrue(!isPinOccludedByOtherItem(pinOnRightEdge, host, listOf(host, lowerOverlap)))
        assertTrue(isPinOccludedByOtherItem(pinOnRightEdge, host, listOf(host, higherOverlap)))
    }

    @Test
    fun clippingColorVariants_noBlackOrPurple_andEncodeDecodeRoundTripAllCombinations() {
        assertEquals(6, ClippingColorVariants.size)
        assertEquals(29, MAX_CLIPPING_DESIGN_INDEX)
        assertEquals(6, ClippingColorVariants.map { it.ornament }.toSet().size)

        for (variant in ClippingColorVariants) {
            for (c in listOf(variant.accent, variant.paperLight, variant.textLight)) {
                val r = (c.red * 255).toInt()
                val g = (c.green * 255).toInt()
                val b = (c.blue * 255).toInt()
                assertTrue("Black prohibited in ${variant.arabicName}", r + g + b > 60)
                val isPurpleHue = b > g + 35 && r > g + 15 && b > 100
                assertTrue("Purple prohibited in ${variant.arabicName}", !isPurpleHue)
            }
        }

        // Legacy 0..4 stay at default color variant 0 with original shapes untouched
        for (shapeIdx in 0..4) {
            assertEquals(shapeIdx, decodeClippingShapeIndex(shapeIdx))
            assertEquals(0, decodeClippingColorVariantIndex(shapeIdx))
            assertEquals(ClippingDesigns[shapeIdx], designForItem(BoardItemType.CLIPPING, shapeIdx))
        }

        // Every shape x color variant round-trips accurately while keeping exact silhouette
        for (shapeIdx in 0..4) {
            for (variantIdx in 0..5) {
                val encoded = encodeClippingDesignIndex(shapeIdx, variantIdx)
                assertTrue(encoded in 0..MAX_CLIPPING_DESIGN_INDEX)
                assertEquals(shapeIdx, decodeClippingShapeIndex(encoded))
                assertEquals(variantIdx, decodeClippingColorVariantIndex(encoded))

                val resolved = designForItem(BoardItemType.CLIPPING, encoded)
                assertEquals(ClippingDesigns[shapeIdx].cornerStyle, resolved.cornerStyle)
                assertEquals(ClippingDesigns[shapeIdx].decorationType, resolved.decorationType)
                if (variantIdx == 0) {
                    assertEquals(ClippingColorOrnament.DEFAULT_NONE, resolved.colorOrnament)
                } else {
                    assertEquals(ClippingColorVariants[variantIdx].accent, resolved.accent)
                    assertEquals(ClippingColorVariants[variantIdx].ornament, resolved.colorOrnament)
                }
            }
        }
    }
}
