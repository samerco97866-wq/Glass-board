package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BoardItemType
import com.example.ui.theme.ClippingColorOrnament
import com.example.ui.theme.ClippingColorVariants
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.NoteCornerStyle
import com.example.ui.theme.NoteDecorationType
import com.example.ui.theme.NoteDesignStyle
import com.example.ui.theme.designForItem
import com.example.ui.theme.designsForType
import com.example.ui.theme.resolveClippingStyle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

fun noteShapeForDesign(design: NoteDesignStyle): Shape {
    return when (design.cornerStyle) {
        // --- 5 Square-Based Clipping ("قصاصة") Silhouettes with Corner Variety ---
        NoteCornerStyle.CLIPPING_SHARP_SQUARE -> RoundedCornerShape(0.dp)

        NoteCornerStyle.CLIPPING_ROUNDED_SQUARE -> RoundedCornerShape(18.dp)

        NoteCornerStyle.CLIPPING_CIRCULAR_EDGE -> RoundedCornerShape(36.dp)

        NoteCornerStyle.CLIPPING_LEAF_MIX -> RoundedCornerShape(
            topStart = 32.dp,
            topEnd = 2.dp,
            bottomStart = 2.dp,
            bottomEnd = 32.dp
        )

        NoteCornerStyle.CLIPPING_FACET_SHARP -> CutCornerShape(
            topStart = 20.dp,
            topEnd = 0.dp,
            bottomStart = 0.dp,
            bottomEnd = 20.dp
        )

        // --- 5 Sticky Note ("ملاحظة") Silhouettes (Unchanged) ---
        NoteCornerStyle.NOTE_PEEL_CURL -> RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 6.dp,
            bottomStart = 34.dp,
            bottomEnd = 10.dp
        )

        NoteCornerStyle.NOTE_PILLOW_SQUIRCLE -> RoundedCornerShape(28.dp)

        NoteCornerStyle.NOTE_TAPED_TOP -> RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 4.dp,
            bottomStart = 10.dp,
            bottomEnd = 22.dp
        )

        NoteCornerStyle.NOTE_SIDE_PULL_TAB -> GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            val tabW = w * 0.055f
            val r = minOf(w, h) * 0.08f
            moveTo(tabW, r)
            quadraticTo(tabW, 0f, tabW + r, 0f)
            lineTo(w - r, 0f)
            quadraticTo(w, 0f, w, r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(tabW + r, h)
            quadraticTo(tabW, h, tabW, h - r)
            lineTo(tabW, h * 0.62f)
            quadraticTo(0f, h * 0.56f, 0f, h * 0.44f)
            quadraticTo(0f, h * 0.32f, tabW, h * 0.28f)
            close()
        }

        NoteCornerStyle.NOTE_DOME_TWIN_TAPE -> GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            val arch = h * 0.07f
            val r = minOf(w, h) * 0.09f
            moveTo(0f, arch + r)
            quadraticTo(w * 0.5f, -arch * 0.8f, w, arch + r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            close()
        }
    }
}

/**
 * 3D Lined Paper renderer with 5 square-based Clipping designs & 5 completely separate Sticky Note designs:
 * - CLIPPING ("قصاصة"): titled square paper clipping (sharp, rounded, circular-curved, leaf-mix, sharp-bevel).
 * - STICKY_NOTE ("ملاحظة"): peelable weak-glue sticky note (no title row).
 * All decorative elements strictly reside in outer margins and never touch or cover written text.
 */
@Composable
fun PaperNoteCard(
    title: String,
    body: String,
    itemType: BoardItemType,
    designIndex: Int,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val design = designForItem(itemType, designIndex)
    val isDark = tokens.isDark
    val isSticky = itemType != BoardItemType.CLIPPING
    val hasTitle = itemType == BoardItemType.CLIPPING || title.isNotBlank()

    val paperTop = if (isDark) design.paperDark else design.paperLight
    val paperBottom = paperTop.copy(
        red = (paperTop.red * 0.89f).coerceIn(0f, 1f),
        green = (paperTop.green * 0.89f).coerceIn(0f, 1f),
        blue = (paperTop.blue * 0.89f).coerceIn(0f, 1f)
    )
    val lineColor = if (isDark) design.lineDark else design.lineLight
    val textColor = if (isDark) design.textDark else design.textLight
    val shape = noteShapeForDesign(design)

    Box(modifier = modifier) {
        // 3D underlying lift / paper-stack shadow layer
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(
                    top = if (isSticky) 8.dp else 4.dp,
                    start = if (isSticky) 5.dp else 3.dp,
                    end = if (isSticky) 2.dp else 0.dp
                )
                .shadow(
                    elevation = if (isSelected) 22.dp else 14.dp,
                    shape = shape,
                    ambientColor = design.accent.copy(alpha = 0.28f),
                    spotColor = tokens.glassShadow
                )
                .background(paperBottom.copy(alpha = 0.72f), shape)
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(
                    elevation = if (isSelected) 22.dp else 14.dp,
                    shape = shape,
                    ambientColor = design.accent.copy(alpha = 0.30f),
                    spotColor = tokens.glassShadow
                )
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            paperTop.copy(alpha = 0.98f),
                            paperBottom.copy(alpha = 0.96f)
                        )
                    )
                )
                .border(
                    width = if (isSelected) 2.6.dp else 1.4.dp,
                    brush = if (isSelected) {
                        Brush.linearGradient(listOf(tokens.palette.primary, tokens.palette.secondary))
                    } else {
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = if (isDark) 0.34f else 0.94f),
                                design.accent.copy(alpha = 0.42f)
                            )
                        )
                    },
                    shape = shape
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // 3D glossy sheen across top edge
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDark) 0.14f else 0.46f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = 34.dp.toPx()
                    )
                )

                // Soft bottom edge paper depth bevel
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            design.accent.copy(alpha = if (isDark) 0.16f else 0.09f)
                        ),
                        startY = size.height - 14.dp.toPx(),
                        endY = size.height
                    )
                )

                // 5 Clipping margin-only decorations vs 5 Sticky Note decorations (never overlapping text)
                when (design.decorationType) {
                    // --- 5 Clippings ("قصاصة") margin-only decorations ---
                    NoteDecorationType.CLIPPING_CORNER_BRACKETS -> {
                        val m = 6.dp.toPx()
                        val bLen = 10.dp.toPx()
                        val sw = 1.8.dp.toPx()
                        val col = design.accent.copy(alpha = 0.72f)
                        // Top-left L
                        drawLine(col, Offset(m, m), Offset(m + bLen, m), sw, StrokeCap.Round)
                        drawLine(col, Offset(m, m), Offset(m, m + bLen), sw, StrokeCap.Round)
                        // Top-right L
                        drawLine(col, Offset(size.width - m, m), Offset(size.width - m - bLen, m), sw, StrokeCap.Round)
                        drawLine(col, Offset(size.width - m, m), Offset(size.width - m, m + bLen), sw, StrokeCap.Round)
                        // Bottom-left L
                        drawLine(col, Offset(m, size.height - m), Offset(m + bLen, size.height - m), sw, StrokeCap.Round)
                        drawLine(col, Offset(m, size.height - m), Offset(m, size.height - m - bLen), sw, StrokeCap.Round)
                        // Bottom-right L
                        drawLine(col, Offset(size.width - m, size.height - m), Offset(size.width - m - bLen, size.height - m), sw, StrokeCap.Round)
                        drawLine(col, Offset(size.width - m, size.height - m), Offset(size.width - m, size.height - m - bLen), sw, StrokeCap.Round)
                    }

                    NoteDecorationType.CLIPPING_DOUBLE_RIM -> {
                        val inset = 6.5.dp.toPx()
                        drawRoundRect(
                            color = design.accent.copy(alpha = 0.34f),
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2, size.height - inset * 2),
                            cornerRadius = CornerRadius(13.dp.toPx()),
                            style = Stroke(width = 1.3.dp.toPx())
                        )
                    }

                    NoteDecorationType.CLIPPING_TOP_DOTS -> {
                        val cy = 9.dp.toPx()
                        val startX = 28.dp.toPx()
                        val endX = size.width - 28.dp.toPx()
                        val count = 7
                        val span = (endX - startX).coerceAtLeast(10f)
                        for (i in 0 until count) {
                            val dx = startX + span * (i.toFloat() / (count - 1))
                            drawCircle(design.accent.copy(alpha = 0.65f), 2.1.dp.toPx(), Offset(dx, cy))
                        }
                    }

                    NoteDecorationType.CLIPPING_SIDE_BAR -> {
                        drawRoundRect(
                            color = design.accent.copy(alpha = 0.72f),
                            topLeft = Offset(size.width - 9.dp.toPx(), 18.dp.toPx()),
                            size = Size(4.dp.toPx(), size.height - 52.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx())
                        )
                        drawLine(
                            color = design.accent.copy(alpha = 0.45f),
                            start = Offset(22.dp.toPx(), size.height - 8.dp.toPx()),
                            end = Offset(size.width - 36.dp.toPx(), size.height - 8.dp.toPx()),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    NoteDecorationType.CLIPPING_DIAGONAL_ACCENT -> {
                        // Crisp ribbon strictly inside outer top-left bevel & bottom edge margin
                        drawLine(
                            color = design.accent,
                            start = Offset(0f, 20.dp.toPx()),
                            end = Offset(20.dp.toPx(), 0f),
                            strokeWidth = 4.5.dp.toPx()
                        )
                        drawLine(
                            color = design.accent.copy(alpha = 0.75f),
                            start = Offset(size.width - 22.dp.toPx(), size.height),
                            end = Offset(size.width, size.height - 22.dp.toPx()),
                            strokeWidth = 4.5.dp.toPx()
                        )
                    }

                    // --- 5 Sticky Notes ("ملاحظة") peelable fridge-note decorations (unchanged) ---
                    NoteDecorationType.PEEL_BOTTOM_LEFT -> {
                        val curl = 26.dp.toPx()
                        val shadowPath = Path().apply {
                            moveTo(0f, size.height - curl)
                            lineTo(curl + 3.dp.toPx(), size.height - curl * 0.4f)
                            lineTo(curl * 0.48f, size.height)
                            close()
                        }
                        drawPath(shadowPath, Color(0x2C102028))
                        val path = Path().apply {
                            moveTo(0f, size.height - curl)
                            lineTo(curl, size.height - curl * 0.5f)
                            lineTo(curl * 0.5f, size.height)
                            close()
                        }
                        drawPath(path, design.accent.copy(alpha = 0.38f))
                    }
                    NoteDecorationType.FRIDGE_MAGNET_DOT -> {
                        val cx = size.width / 2f
                        val cy = 11.dp.toPx()
                        drawCircle(Color(0x45102028), 7.dp.toPx(), Offset(cx + 1.5f, cy + 2.5f))
                        drawCircle(design.accent, 6.2.dp.toPx(), Offset(cx, cy))
                        drawCircle(Color.White.copy(alpha = 0.85f), 2.2.dp.toPx(), Offset(cx - 1.8f, cy - 1.8f))
                    }
                    NoteDecorationType.TOP_CENTER_MASKING_TAPE -> {
                        val tapeW = 58.dp.toPx()
                        drawRoundRect(
                            color = Color(0x24102028),
                            topLeft = Offset((size.width - tapeW) / 2f + 1.5f, 3.5.dp.toPx()),
                            size = Size(tapeW, 12.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx())
                        )
                        drawRoundRect(
                            color = design.accent.copy(alpha = 0.36f),
                            topLeft = Offset((size.width - tapeW) / 2f, 2.dp.toPx()),
                            size = Size(tapeW, 12.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx())
                        )
                    }
                    NoteDecorationType.SIDE_PEEL_TAB -> {
                        drawRoundRect(
                            color = design.accent.copy(alpha = 0.65f),
                            topLeft = Offset(3.dp.toPx(), size.height * 0.32f),
                            size = Size(5.dp.toPx(), size.height * 0.28f),
                            cornerRadius = CornerRadius(2.5.dp.toPx())
                        )
                    }
                    NoteDecorationType.DUAL_TOP_CORNER_TAPE -> {
                        val w = 26.dp.toPx()
                        drawRoundRect(design.accent.copy(alpha = 0.44f), Offset(10.dp.toPx(), 10.dp.toPx()), Size(w, 7.dp.toPx()), CornerRadius(3.dp.toPx()))
                        drawRoundRect(design.accent.copy(alpha = 0.44f), Offset(size.width - w - 10.dp.toPx(), 10.dp.toPx()), Size(w, 7.dp.toPx()), CornerRadius(3.dp.toPx()))
                    }
                }

                // Subtle color-variant minor ornaments strictly in outer margins (never overlapping text)
                if (itemType == BoardItemType.CLIPPING) {
                    val ornCol = design.accent.copy(alpha = if (isDark) 0.62f else 0.48f)
                    when (design.colorOrnament) {
                        ClippingColorOrnament.DEFAULT_NONE -> Unit
                        ClippingColorOrnament.CORNER_DIAMONDS -> {
                            val d = 3.dp.toPx()
                            val inset = 9.5.dp.toPx()
                            val corners = listOf(
                                Offset(inset, size.height - inset),
                                Offset(size.width - inset, size.height - inset)
                            )
                            corners.forEach { c ->
                                val diamond = Path().apply {
                                    moveTo(c.x, c.y - d)
                                    lineTo(c.x + d, c.y)
                                    lineTo(c.x, c.y + d)
                                    lineTo(c.x - d, c.y)
                                    close()
                                }
                                drawPath(diamond, ornCol)
                            }
                        }
                        ClippingColorOrnament.TOP_TICK_DASHES -> {
                            val y = 6.5.dp.toPx()
                            val cx = size.width / 2f
                            val seg = 11.dp.toPx()
                            drawLine(ornCol, Offset(cx - seg * 1.9f, y), Offset(cx - seg * 0.9f, y), 1.8.dp.toPx(), StrokeCap.Round)
                            drawCircle(ornCol, 1.8.dp.toPx(), Offset(cx, y))
                            drawLine(ornCol, Offset(cx + seg * 0.9f, y), Offset(cx + seg * 1.9f, y), 1.8.dp.toPx(), StrokeCap.Round)
                        }
                        ClippingColorOrnament.SIDE_MINI_DOTS -> {
                            val lx = 7.5.dp.toPx()
                            val baseY = size.height / 2f
                            val gap = 10.dp.toPx()
                            for (k in -1..1) {
                                drawCircle(ornCol, 1.9.dp.toPx(), Offset(lx, baseY + k * gap))
                            }
                        }
                        ClippingColorOrnament.CORNER_SPARKLES -> {
                            val cx = size.width - 11.dp.toPx()
                            val cy = 10.dp.toPx()
                            val arm = 3.8.dp.toPx()
                            drawLine(ornCol, Offset(cx - arm, cy), Offset(cx + arm, cy), 1.4.dp.toPx(), StrokeCap.Round)
                            drawLine(ornCol, Offset(cx, cy - arm), Offset(cx, cy + arm), 1.4.dp.toPx(), StrokeCap.Round)
                            drawCircle(ornCol.copy(alpha = 0.7f), 1.4.dp.toPx(), Offset(11.dp.toPx(), size.height - 9.dp.toPx()))
                        }
                        ClippingColorOrnament.BOTTOM_FLOURISH -> {
                            val y = size.height - 6.5.dp.toPx()
                            val cx = size.width / 2f
                            val arm = 18.dp.toPx()
                            drawLine(ornCol, Offset(cx - arm, y), Offset(cx + arm, y), 1.6.dp.toPx(), StrokeCap.Round)
                            drawCircle(ornCol, 2.2.dp.toPx(), Offset(cx, y))
                        }
                    }
                }
            }

            val scrollState = rememberScrollState()
            var bodyLayoutResult by remember(body) { mutableStateOf<TextLayoutResult?>(null) }
            LaunchedEffect(body) {
                scrollState.scrollTo(0)
            }
            val density = LocalDensity.current
            val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.5.sp,
                lineHeight = 25.sp,
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.None
                )
            )
            val fallbackLineStepPx = with(density) { 25.sp.toPx() }
            val startPad = if (design.cornerStyle == NoteCornerStyle.NOTE_SIDE_PULL_TAB) 24.dp else 20.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = startPad,
                        end = 20.dp,
                        top = if (hasTitle) 18.dp else 22.dp,
                        bottom = 14.dp
                    )
            ) {
                if (hasTitle) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = design.accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                val isScrollableClipping = itemType == BoardItemType.CLIPPING
                val canScrollContent = isScrollableClipping && scrollState.maxValue > 0

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .then(
                            if (canScrollContent) {
                                Modifier.pointerInput(scrollState.maxValue > 0) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var totalDx = 0f
                                        var totalDy = 0f
                                        var lastPos = down.position
                                        var lockedScroll = false
                                        // Must stay slightly below CanvasScreen's item dragStartThresholdPx (0.40 * touchSlop, 4..8px)
                                        // so vertical scrolling inside long clippings wins before card drag activates.
                                        val slop = (viewConfiguration.touchSlop * 0.35f).coerceIn(3f, 7f)
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            if (event.changes.count { it.pressed } > 1) {
                                                break
                                            }
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                if (lockedScroll) change.consume()
                                                break
                                            }
                                            val delta = change.position - lastPos
                                            lastPos = change.position
                                            totalDx += delta.x
                                            totalDy += delta.y

                                            if (!lockedScroll) {
                                                if (hypot(totalDx, totalDy) >= slop) {
                                                    if (abs(totalDy) >= abs(totalDx)) {
                                                        lockedScroll = true
                                                    } else {
                                                        // Horizontal drag -> let parent board drag the clipping item
                                                        break
                                                    }
                                                }
                                            }
                                            if (lockedScroll) {
                                                scrollState.dispatchRawDelta(-delta.y)
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    val viewportHeightDp = maxHeight
                    val maxVisibleLines = ((with(density) { maxHeight.toPx() }) / fallbackLineStepPx)
                        .toInt()
                        .coerceAtLeast(1)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isScrollableClipping) {
                                    Modifier.verticalScroll(scrollState, enabled = false)
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = viewportHeightDp)
                        ) {
                            // Ruled notebook lines drawn precisely at line-box boundaries so Arabic text sits cleanly between lines
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val layout = bodyLayoutResult
                                val stepPx = if (layout != null && layout.lineCount > 0) {
                                    (layout.getLineBottom(0) - layout.getLineTop(0)).coerceAtLeast(18.dp.toPx())
                                } else {
                                    fallbackLineStepPx
                                }
                                val strokePx = 1.dp.toPx()
                                var lastLineY = 0f

                                if (layout != null && layout.lineCount > 0) {
                                    val renderedLines = if (isScrollableClipping) {
                                        layout.lineCount
                                    } else {
                                        minOf(layout.lineCount, maxVisibleLines)
                                    }
                                    for (i in 0 until renderedLines) {
                                        val ruleY = (layout.getLineBottom(i) - 0.5.dp.toPx())
                                            .coerceAtMost(size.height - 1.dp.toPx())
                                        drawLine(
                                            color = lineColor,
                                            start = Offset(0f, ruleY),
                                            end = Offset(size.width, ruleY),
                                            strokeWidth = strokePx
                                        )
                                        lastLineY = ruleY
                                    }
                                } else {
                                    lastLineY = stepPx - 0.5.dp.toPx()
                                    if (lastLineY < size.height - 2.dp.toPx()) {
                                        drawLine(
                                            color = lineColor,
                                            start = Offset(0f, lastLineY),
                                            end = Offset(size.width, lastLineY),
                                            strokeWidth = strokePx
                                        )
                                    }
                                }

                                var blankY = lastLineY + stepPx
                                while (blankY < size.height - 2.dp.toPx()) {
                                    drawLine(
                                        color = lineColor,
                                        start = Offset(0f, blankY),
                                        end = Offset(size.width, blankY),
                                        strokeWidth = strokePx
                                    )
                                    blankY += stepPx
                                }
                            }

                            Text(
                                text = body.ifBlank { "اضغط للتعديل وإضافة نص..." },
                                style = bodyStyle,
                                color = if (body.isBlank()) textColor.copy(alpha = 0.5f) else textColor,
                                maxLines = if (isScrollableClipping) Int.MAX_VALUE else maxVisibleLines,
                                overflow = if (isScrollableClipping) TextOverflow.Clip else TextOverflow.Ellipsis,
                                onTextLayout = { bodyLayoutResult = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = if (canScrollContent) 8.dp else 0.dp)
                                    .testTag("paper_note_body_text")
                            )
                        }
                    }

                    // Slim glass scroll track & thumb indicator when clipping text overflows vertically
                    if (canScrollContent) {
                        val trackHeightPx = with(density) { viewportHeightDp.toPx() }.coerceAtLeast(1f)
                        val totalContentPx = (trackHeightPx + scrollState.maxValue).coerceAtLeast(trackHeightPx)
                        val thumbFraction = (trackHeightPx / totalContentPx).coerceIn(0.18f, 0.75f)
                        val thumbHeightPx = trackHeightPx * thumbFraction
                        val progress = (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
                        val thumbTopPx = (trackHeightPx - thumbHeightPx) * progress
                        val thumbHeightDp = with(density) { thumbHeightPx.toDp() }

                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .width(3.5.dp)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(design.accent.copy(alpha = 0.14f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(0, thumbTopPx.roundToInt()) }
                                    .width(3.5.dp)
                                    .height(thumbHeightDp)
                                    .clip(CircleShape)
                                    .background(design.accent.copy(alpha = 0.72f))
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Horizontal selector displaying the exact 5 distinct shapes for the chosen element type
 * (square-based ClippingDesigns vs peelable StickyNoteDesigns).
 */
@Composable
fun NoteDesignPickerRow(
    itemType: BoardItemType,
    selectedDesignIndex: Int,
    onSelectDesign: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedColorVariant: Int = 0
) {
    val tokens = LocalGlassTokens.current
    val pool = designsForType(itemType)
    val safeSelected = selectedDesignIndex.coerceAtLeast(0) % pool.size
    val isClipping = itemType == BoardItemType.CLIPPING
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = modifier
    ) {
        items(pool, key = { "${itemType.name}_${it.id}" }) { baseDesign ->
            val design = if (isClipping && selectedColorVariant > 0) {
                resolveClippingStyle(baseDesign.id, selectedColorVariant)
            } else {
                baseDesign
            }
            val selected = design.id == safeSelected
            val bg = if (tokens.isDark) design.paperDark else design.paperLight
            val shape = noteShapeForDesign(design)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(92.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectDesign(design.id) }
                    .padding(4.dp)
                    .testTag("note_design_option_${design.id}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(
                            width = if (isClipping) 64.dp else 82.dp,
                            height = if (isClipping) 64.dp else 58.dp
                        )
                        .shadow(if (selected) 10.dp else 4.dp, shape)
                        .clip(shape)
                        .background(bg)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) tokens.palette.primary else design.accent.copy(alpha = 0.55f),
                            shape = shape
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(4.dp)
                            .background(design.accent, RoundedCornerShape(2.dp))
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = design.arabicName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) tokens.palette.primary else tokens.textSecondary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Horizontal color-variant picker for any chosen Clipping shape.
 * Renders each color option using the exact currently selected clipping silhouette plus its accent ornament.
 */
@Composable
fun ClippingColorPickerRow(
    selectedShapeIndex: Int,
    selectedColorVariant: Int,
    onSelectColorVariant: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val safeVariant = selectedColorVariant.coerceIn(0, ClippingColorVariants.lastIndex)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = modifier
    ) {
        items(ClippingColorVariants, key = { "clip_color_${it.id}" }) { variant ->
            val resolved = resolveClippingStyle(selectedShapeIndex, variant.id)
            val selected = variant.id == safeVariant
            val bg = if (tokens.isDark) resolved.paperDark else resolved.paperLight
            val shape = noteShapeForDesign(resolved)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(68.dp)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectColorVariant(variant.id) }
                    .padding(4.dp)
                    .testTag("clipping_color_option_${variant.id}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(if (selected) 8.dp else 3.dp, shape)
                        .clip(shape)
                        .background(bg)
                        .border(
                            width = if (selected) 2.5.dp else 1.2.dp,
                            color = if (selected) tokens.palette.primary else resolved.accent.copy(alpha = 0.65f),
                            shape = shape
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val accent = resolved.accent
                        when (resolved.colorOrnament) {
                            ClippingColorOrnament.DEFAULT_NONE -> {
                                drawCircle(accent, 6.dp.toPx(), center)
                            }
                            ClippingColorOrnament.CORNER_DIAMONDS -> {
                                val d = 2.6.dp.toPx()
                                val inset = 8.dp.toPx()
                                val pt = Offset(size.width - inset, size.height - inset)
                                val p = Path().apply {
                                    moveTo(pt.x, pt.y - d); lineTo(pt.x + d, pt.y)
                                    lineTo(pt.x, pt.y + d); lineTo(pt.x - d, pt.y); close()
                                }
                                drawPath(p, accent.copy(alpha = 0.85f))
                                drawCircle(accent, 5.5.dp.toPx(), center)
                            }
                            ClippingColorOrnament.TOP_TICK_DASHES -> {
                                drawLine(accent, Offset(14.dp.toPx(), 7.dp.toPx()), Offset(size.width - 14.dp.toPx(), 7.dp.toPx()), 1.8.dp.toPx(), StrokeCap.Round)
                                drawCircle(accent, 5.5.dp.toPx(), center)
                            }
                            ClippingColorOrnament.SIDE_MINI_DOTS -> {
                                val lx = 7.dp.toPx()
                                drawCircle(accent, 1.8.dp.toPx(), Offset(lx, center.y - 6.dp.toPx()))
                                drawCircle(accent, 1.8.dp.toPx(), Offset(lx, center.y + 6.dp.toPx()))
                                drawCircle(accent, 5.5.dp.toPx(), center)
                            }
                            ClippingColorOrnament.CORNER_SPARKLES -> {
                                val cx = size.width - 10.dp.toPx()
                                val cy = 10.dp.toPx()
                                drawLine(accent, Offset(cx - 3.dp.toPx(), cy), Offset(cx + 3.dp.toPx(), cy), 1.4.dp.toPx(), StrokeCap.Round)
                                drawLine(accent, Offset(cx, cy - 3.dp.toPx()), Offset(cx, cy + 3.dp.toPx()), 1.4.dp.toPx(), StrokeCap.Round)
                                drawCircle(accent, 5.5.dp.toPx(), center)
                            }
                            ClippingColorOrnament.BOTTOM_FLOURISH -> {
                                val y = size.height - 7.dp.toPx()
                                drawLine(accent, Offset(12.dp.toPx(), y), Offset(size.width - 12.dp.toPx(), y), 1.8.dp.toPx(), StrokeCap.Round)
                                drawCircle(accent, 5.5.dp.toPx(), center)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = variant.arabicName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) tokens.palette.primary else tokens.textSecondary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
