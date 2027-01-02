package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAdaptiveSpec
import com.example.ui.theme.LocalGlassTokens

@Composable
fun GlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalGlassTokens.current
    val palette = tokens.palette
    val start = if (tokens.isDark) palette.darkCanvasStart else palette.lightCanvasStart
    val end = if (tokens.isDark) palette.darkCanvasEnd else palette.lightCanvasEnd

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(start, end)))
    ) {
        // Multi-layered luminous aurora orbs + diagonal glass prism sheen cached per size/theme
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) {
                        return@drawWithCache onDrawBehind {}
                    }
                    val maxDim = size.maxDimension
                    val orbAlphaPrimary = if (tokens.isDark) 0.28f else 0.24f
                    val orbAlphaSecondary = if (tokens.isDark) 0.24f else 0.20f
                    val orbAlphaTertiary = if (tokens.isDark) 0.20f else 0.18f

                    val center1 = Offset(w * 0.84f, h * 0.14f)
                    val radius1 = maxDim * 0.52f
                    val brush1 = Brush.radialGradient(
                        colors = listOf(palette.primary.copy(alpha = orbAlphaPrimary), Color.Transparent),
                        center = center1,
                        radius = radius1
                    )
                    val center2 = Offset(w * 0.14f, h * 0.84f)
                    val radius2 = maxDim * 0.54f
                    val brush2 = Brush.radialGradient(
                        colors = listOf(palette.secondary.copy(alpha = orbAlphaSecondary), Color.Transparent),
                        center = center2,
                        radius = radius2
                    )
                    val center3 = Offset(w * 0.52f, h * 0.48f)
                    val radius3 = maxDim * 0.44f
                    val brush3 = Brush.radialGradient(
                        colors = listOf(palette.tertiary.copy(alpha = orbAlphaTertiary), Color.Transparent),
                        center = center3,
                        radius = radius3
                    )
                    val beamBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (tokens.isDark) 0.04f else 0.16f),
                            Color.Transparent
                        ),
                        start = Offset(0f, h * 0.1f),
                        end = Offset(w, h * 0.75f)
                    )
                    onDrawBehind {
                        drawCircle(brush = brush1, center = center1, radius = radius1)
                        drawCircle(brush = brush2, center = center2, radius = radius2)
                        drawCircle(brush = brush3, center = center3, radius = radius3)
                        drawRect(brush = beamBrush)
                    }
                }
        )
        content()
    }
}

/**
 * Renders a soft, local drop shadow directly into the composable's draw pass using [drawOutline]
 * instead of HWUI's window-space elevation shadow (`Modifier.shadow`).
 *
 * Inside `graphicsLayer { translationX/translationY }` canvas nodes, Android's HWUI elevation
 * shadows can lag or leave a trailing ghost behind dragged items; drawing the shadow in the
 * node's own coordinate space keeps it locked pixel-for-pixel to the card during drag, pan, and zoom.
 */
fun Modifier.canvasCardShadow(
    shape: Shape,
    color: Color,
    isSelected: Boolean = false
): Modifier = drawBehind {
    if (size.width <= 0f || size.height <= 0f || color.alpha <= 0f) return@drawBehind
    val baseAlpha = (color.alpha * if (isSelected) 0.58f else 0.42f).coerceIn(0f, 0.32f)
    val layers = if (isSelected) {
        arrayOf(
            Triple(6.dp.toPx(), 10.dp.toPx(), baseAlpha * 0.42f),
            Triple(3.dp.toPx(), 5.dp.toPx(), baseAlpha * 0.62f),
            Triple(1.dp.toPx(), 2.dp.toPx(), baseAlpha * 0.85f)
        )
    } else {
        arrayOf(
            Triple(4.dp.toPx(), 6.dp.toPx(), baseAlpha * 0.45f),
            Triple(1.5.dp.toPx(), 2.5.dp.toPx(), baseAlpha * 0.78f)
        )
    }
    for ((spread, offsetY, alpha) in layers) {
        val w = size.width + spread * 2f
        val h = size.height + spread * 2f
        val outline = shape.createOutline(Size(w, h), layoutDirection, this)
        translate(left = -spread, top = offsetY - spread) {
            drawOutline(outline = outline, color = color.copy(alpha = alpha))
        }
    }
}

/**
 * Pronounced iOS-27 3D frosted glass card with:
 * - Multi-layered ambient & colored elevation shadow
 * - Translucent frosted gradient body
 * - Specular top-edge inner gloss sheen
 * - Crisp 1.4dp luminous rim border
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    elevated: Boolean = false,
    elevation: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalGlassTokens.current
    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null
    val scaleModifier = if (interactionSource != null) {
        val isPressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (isPressed) 0.975f else 1f,
            animationSpec = spring(stiffness = Spring.StiffnessMedium),
            label = "glass_card_press"
        )
        Modifier.scale(scale)
    } else {
        Modifier
    }

    val isDark = tokens.isDark
    val primaryColor = tokens.palette.primary
    val bgBrush = remember(isDark, elevated) {
        val topTint = if (isDark) {
            if (elevated) Color(0xCC284857) else Color(0xAE203C49)
        } else {
            if (elevated) Color(0xEAFFFFFF) else Color(0xCEFFFFFF)
        }
        val bottomTint = if (isDark) {
            if (elevated) Color(0xB319323E) else Color(0x94162C37)
        } else {
            if (elevated) Color(0xC2F1FAFC) else Color(0xA6E8F5F8)
        }
        Brush.verticalGradient(listOf(topTint, bottomTint))
    }

    val borderBrush = remember(isDark, primaryColor) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.52f else 0.95f),
                primaryColor.copy(alpha = if (isDark) 0.25f else 0.22f),
                Color.White.copy(alpha = if (isDark) 0.16f else 0.55f)
            )
        )
    }

    val baseMod = modifier
        .then(scaleModifier)
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = primaryColor.copy(alpha = 0.28f),
            spotColor = tokens.glassShadow
        )
        .clip(shape)
        .background(bgBrush)
        .drawWithCache {
            val specularBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isDark) 0.14f else 0.55f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = size.height * 0.38f
            )
            val radius = CornerRadius(24.dp.toPx())
            onDrawBehind {
                drawRoundRect(brush = specularBrush, cornerRadius = radius)
            }
        }
        .border(width = 1.4.dp, brush = borderBrush, shape = shape)
        .let { m ->
            if (onClick != null && interactionSource != null) {
                m.clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onClick
                )
            } else m
        }

    Box(modifier = baseMod, content = content)
}

/**
 * 3D Glossy Glass Pill Button with luminous specular highlight, shadow, and tactile press spring.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color? = null,
    secondaryAccent: Color? = null,
    shape: Shape = RoundedCornerShape(18.dp),
    content: @Composable RowScope.() -> Unit
) {
    val tokens = LocalGlassTokens.current
    val basePrimary = accentColor ?: tokens.palette.primary
    val baseSecondary = secondaryAccent ?: tokens.palette.secondary
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glass_btn_scale"
    )

    val fillBrush = if (enabled) {
        Brush.linearGradient(
            colors = listOf(
                basePrimary,
                Color(
                    red = (basePrimary.red * 0.85f + baseSecondary.red * 0.15f).coerceIn(0f, 1f),
                    green = (basePrimary.green * 0.85f + baseSecondary.green * 0.15f).coerceIn(0f, 1f),
                    blue = (basePrimary.blue * 0.85f + baseSecondary.blue * 0.15f).coerceIn(0f, 1f),
                    alpha = 0.96f
                )
            )
        )
    } else {
        Brush.linearGradient(listOf(basePrimary.copy(alpha = 0.35f), basePrimary.copy(alpha = 0.35f)))
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .scale(scale)
            .shadow(
                elevation = if (enabled) 12.dp else 0.dp,
                shape = shape,
                ambientColor = basePrimary.copy(alpha = 0.45f),
                spotColor = basePrimary.copy(alpha = 0.45f)
            )
            .clip(shape)
            .background(fillBrush)
            .drawBehind {
                // Glossy top-half 3D glass shine
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.55f
                    )
                )
            }
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.18f))
                ),
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White),
                onClick = onClick
            )
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 20.dp, vertical = 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
fun BackupPasswordDialog(
    title: String,
    description: String,
    confirmLabel: String,
    isLoading: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("كلمة مرور التشفير") },
                    singleLine = true,
                    enabled = !isLoading,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (visible) "إخفاء كلمة المرور" else "إظهار كلمة المرور"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.length >= 4 && !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("backup_password_confirm_button")
            ) {
                Text(text = if (isLoading) "جارٍ المعالجة..." else confirmLabel, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun GlassCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    accentColor: Color? = null,
    visualSize: Dp = 42.dp,
    content: @Composable () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val highlight = accentColor ?: tokens.palette.primary
    val bgBrush = when {
        active -> Brush.linearGradient(listOf(highlight, highlight.copy(alpha = 0.85f)))
        tokens.isDark -> Brush.verticalGradient(listOf(Color(0xD9284857), Color(0xB819323E)))
        else -> Brush.verticalGradient(listOf(Color(0xF5FFFFFF), Color(0xDCF0F9FB)))
    }
    val borderColor = if (active) Color.White.copy(alpha = 0.72f)
    else Color.White.copy(alpha = if (tokens.isDark) 0.34f else 0.92f)

    val minTouchTarget = if (visualSize + 6.dp > 48.dp) visualSize + 6.dp else 48.dp
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(minTouchTarget)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(visualSize)
                .shadow(
                    elevation = if (active) 10.dp else 6.dp,
                    shape = CircleShape,
                    ambientColor = if (active) highlight.copy(alpha = 0.45f) else tokens.glassShadow,
                    spotColor = tokens.glassShadow
                )
                .clip(CircleShape)
                .background(bgBrush)
                .border(1.2.dp, borderColor, CircleShape)
        ) {
            content()
        }
    }
}

/**
 * Floating circular Music Play/Pause & Mute controls positioned unobtrusively on bottom-end corner.
 */
@Composable
fun FloatingMusicControls(
    isPlaying: Boolean,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (adaptive.isTablet) 6.dp else 2.dp),
        modifier = modifier
    ) {
        GlassCircleIconButton(
            onClick = onToggleMute,
            active = isMuted,
            accentColor = tokens.palette.secondary,
            visualSize = adaptive.musicMuteButtonVisualSize,
            modifier = Modifier.testTag("floating_mute_music_button")
        ) {
            Icon(
                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                contentDescription = if (isMuted) "إلغاء كتم الموسيقى" else "كتم الموسيقى",
                tint = if (isMuted) Color.White else tokens.textPrimary,
                modifier = Modifier.size(adaptive.musicMuteIconSize)
            )
        }

        GlassCircleIconButton(
            onClick = onTogglePlayPause,
            active = isPlaying,
            accentColor = tokens.palette.primary,
            visualSize = adaptive.musicButtonVisualSize,
            modifier = Modifier.testTag("floating_music_toggle_button")
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.MusicNote,
                contentDescription = if (isPlaying) "إيقاف الموسيقى" else "تشغيل الموسيقى",
                tint = if (isPlaying) Color.White else tokens.textPrimary,
                modifier = Modifier.size(adaptive.musicButtonIconSize)
            )
        }
    }
}

