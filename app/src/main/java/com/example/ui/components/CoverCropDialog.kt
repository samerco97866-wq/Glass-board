package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.MediaStorageManager
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Interactive cover cropper matching the board card cover aspect ratio (1.92 : 1).
 * Lets the user pan & zoom the selected photo so faces or focal subjects fit inside the crop frame.
 */
@Composable
fun CoverCropDialog(
    sourceUri: Uri,
    onDismiss: () -> Unit,
    onConfirmCroppedUri: (Uri) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val mediaStorage = remember(context) { MediaStorageManager(context) }

    var previewBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(sourceUri) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var userZoom by remember(sourceUri) { mutableFloatStateOf(1f) }
    var panOffset by remember(sourceUri) { mutableStateOf(Offset.Zero) }

    DisposableEffect(sourceUri) {
        onDispose {
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
            previewBitmap = null
        }
    }

    LaunchedEffect(sourceUri) {
        isLoading = true
        val res = mediaStorage.loadExifPreviewBitmap(sourceUri, maxDim = 1280)
        res.onSuccess { bmp ->
            val old = previewBitmap
            previewBitmap = bmp
            if (old != null && old !== bmp && !old.isRecycled) {
                old.recycle()
            }
            isLoading = false
        }.onFailure { err ->
            isLoading = false
            onError(err.message ?: "تعذر تحميل الصورة للقص")
            onDismiss()
        }
    }

    fun clampPan(rawPan: Offset, zoom: Float): Offset {
        val bmp = previewBitmap ?: return Offset.Zero
        if (boxSize.width <= 0 || boxSize.height <= 0 || bmp.width <= 0 || bmp.height <= 0) {
            return Offset.Zero
        }
        val bw = boxSize.width.toFloat()
        val bh = boxSize.height.toFloat()
        val baseScale = max(bw / bmp.width.toFloat(), bh / bmp.height.toFloat())
        val totalScale = baseScale * zoom
        val dispW = bmp.width * totalScale
        val dispH = bmp.height * totalScale
        val maxPanX = ((dispW - bw) / 2f).coerceAtLeast(0f)
        val maxPanY = ((dispH - bh) / 2f).coerceAtLeast(0f)
        return Offset(
            x = rawPan.x.coerceIn(-maxPanX, maxPanX),
            y = rawPan.y.coerceIn(-maxPanY, maxPanY)
        )
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassCard(
            elevated = true,
            shape = RoundedCornerShape(28.dp),
            elevation = 18.dp,
            modifier = Modifier
                .widthIn(max = com.example.ui.theme.LocalAdaptiveSpec.current.dialogMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Crop,
                        contentDescription = null,
                        tint = tokens.palette.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ضبط واقتصاص صورة الغلاف",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, enabled = !isSaving) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = tokens.textSecondary)
                    }
                }

                Text(
                    text = "اسحب الصورة بإصبعك أو قرّبها لاختيار الجزء الظاهر داخل الغلاف.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary
                )

                // Crop Viewport in physical LTR coordinates matching card landscape ratio (1.92:1)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.92f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(tokens.glassSurface)
                            .border(2.dp, tokens.palette.primary, RoundedCornerShape(18.dp))
                            .onSizeChanged { newSize ->
                                boxSize = newSize
                                panOffset = clampPan(panOffset, userZoom)
                            }
                            .pointerInput(previewBitmap) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextZoom = (userZoom * zoom).coerceIn(1f, 3.5f)
                                    val zoomedPan = panOffset * (nextZoom / userZoom) + pan
                                    userZoom = nextZoom
                                    panOffset = clampPan(zoomedPan, nextZoom)
                                }
                            }
                            .testTag("cover_crop_viewport")
                    ) {
                        val bmp = previewBitmap
                        if (isLoading || bmp == null || bmp.isRecycled) {
                            CircularProgressIndicator(color = tokens.palette.primary)
                        } else {
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                            ) {
                                val bw = size.width
                                val bh = size.height
                                val baseScale = max(bw / bmp.width.toFloat(), bh / bmp.height.toFloat())
                                val totalScale = baseScale * userZoom
                                val dispW = bmp.width * totalScale
                                val dispH = bmp.height * totalScale
                                val clamped = clampPan(panOffset, userZoom)
                                val imgLeft = bw / 2f - dispW / 2f + clamped.x
                                val imgTop = bh / 2f - dispH / 2f + clamped.y

                                drawImage(
                                    image = imageBitmap,
                                    dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                                    dstSize = IntSize(dispW.roundToInt().coerceAtLeast(1), dispH.roundToInt().coerceAtLeast(1))
                                )

                                // Rule-of-thirds visual crop guide
                                val gridColor = Color.White.copy(alpha = 0.42f)
                                drawLine(gridColor, Offset(bw / 3f, 0f), Offset(bw / 3f, bh), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(bw * 2f / 3f, 0f), Offset(bw * 2f / 3f, bh), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(0f, bh / 3f), Offset(bw, bh / 3f), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(0f, bh * 2f / 3f), Offset(bw, bh * 2f / 3f), strokeWidth = 1.dp.toPx())
                            }
                        }
                    }
                }

                // Zoom Slider + Reset Center button for effortless precision
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = "تكبير",
                        tint = tokens.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Slider(
                        value = userZoom,
                        onValueChange = { z ->
                            val next = z.coerceIn(1f, 3.5f)
                            val adjusted = panOffset * (next / userZoom)
                            userZoom = next
                            panOffset = clampPan(adjusted, next)
                        },
                        valueRange = 1f..3.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.palette.primary,
                            activeTrackColor = tokens.palette.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cover_crop_zoom_slider")
                    )
                    IconButton(
                        onClick = {
                            userZoom = 1f
                            panOffset = Offset.Zero
                        },
                        enabled = !isSaving
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = "إعادة التوسيط",
                            tint = tokens.palette.primary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("إلغاء")
                    }

                    GlassButton(
                        onClick = {
                            val bmp = previewBitmap ?: return@GlassButton
                            if (boxSize.width <= 0 || boxSize.height <= 0 || isSaving) return@GlassButton
                            isSaving = true
                            val bw = boxSize.width.toFloat()
                            val bh = boxSize.height.toFloat()
                            val baseScale = max(bw / bmp.width.toFloat(), bh / bmp.height.toFloat())
                            val totalScale = baseScale * userZoom
                            val dispW = bmp.width * totalScale
                            val dispH = bmp.height * totalScale
                            val clamped = clampPan(panOffset, userZoom)
                            val imgLeft = bw / 2f - dispW / 2f + clamped.x
                            val imgTop = bh / 2f - dispH / 2f + clamped.y

                            val normLeft = ((0f - imgLeft) / dispW).coerceIn(0f, 0.98f)
                            val normTop = ((0f - imgTop) / dispH).coerceIn(0f, 0.98f)
                            val normRight = ((bw - imgLeft) / dispW).coerceIn(normLeft + 0.02f, 1f)
                            val normBottom = ((bh - imgTop) / dispH).coerceIn(normTop + 0.02f, 1f)

                            scope.launch {
                                val res = mediaStorage.saveCroppedCoverToCache(
                                    uri = sourceUri,
                                    normLeft = normLeft,
                                    normTop = normTop,
                                    normRight = normRight,
                                    normBottom = normBottom
                                )
                                isSaving = false
                                res.onSuccess { croppedUri ->
                                    onConfirmCroppedUri(croppedUri)
                                }.onFailure { err ->
                                    onError(err.message ?: "تعذر حفظ قص الغلاف")
                                }
                            }
                        },
                        enabled = previewBitmap != null && !isLoading && !isSaving,
                        accentColor = tokens.palette.secondary,
                        secondaryAccent = tokens.palette.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("confirm_cover_crop_button")
                    ) {
                        Text(
                            text = if (isSaving) "جارٍ القص..." else "تأكيد القص",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
